const b64url = (buf) =>
  btoa(String.fromCharCode(...new Uint8Array(buf))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const encode = (obj) => b64url(new TextEncoder().encode(JSON.stringify(obj)));

// Token akses Google dari service account
async function accessToken(sa) {
  const now = Math.floor(Date.now() / 1000);
  const unsigned = encode({ alg: 'RS256', typ: 'JWT' }) + '.' + encode({
    iss: sa.client_email,
    scope: 'https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging',
    aud: sa.token_uri, iat: now, exp: now + 3600,
  });
  const pem = sa.private_key.replace(/-----[^-]+-----|\s/g, '');
  const key = await crypto.subtle.importKey(
    'pkcs8', Uint8Array.from(atob(pem), (c) => c.charCodeAt(0)),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const signature = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(unsigned));
  const res = await fetch(sa.token_uri, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: unsigned + '.' + b64url(signature),
    }),
  });
  return (await res.json()).access_token;
}

const DAY = 86400000;
const firestore = (sa) =>
  `https://firestore.googleapis.com/v1/projects/${sa.project_id}/databases/(default)/documents`;
const userId = (auth) =>
  JSON.parse(atob(auth.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))).user_id;

// Foto/video status disimpan di KV (binding MEDIA) dan hilang sendiri setelah 24 jam
async function media(request, env, url) {
  const reply = (status, text) => new Response(text, { status });
  if (!env.MEDIA) return reply(500, 'binding MEDIA belum dibuat');
  const key = url.pathname.slice('/media/'.length);
  if (request.method === 'GET') {
    const { value, metadata } = await env.MEDIA.getWithMetadata(key, 'stream');
    if (!value) return reply(404, 'sudah kedaluwarsa');
    return new Response(value, { headers: { 'Content-Type': metadata?.type || 'application/octet-stream' } });
  }

  const auth = request.headers.get('Authorization') || '';
  let uid;
  try { uid = userId(auth); } catch { return reply(403, 'ditolak'); }
  if (!/^[A-Za-z0-9]+$/.test(uid)) return reply(403, 'ditolak');
  // Firestore yang memeriksa keaslian token
  const base = firestore(JSON.parse(env.SERVICE_ACCOUNT));
  const check = await fetch(`${base}/statuses/${uid}`, { headers: { Authorization: auth } });
  if (check.status !== 200 && check.status !== 404) return reply(403, 'ditolak');

  if (request.method === 'DELETE') {
    if (!key.startsWith(uid + '/')) return reply(403, 'ditolak');
    await env.MEDIA.delete(key);
    return reply(200, 'terhapus');
  }
  if (request.method !== 'POST') return reply(405, 'tidak didukung');
  const type = request.headers.get('Content-Type') || '';
  if (!/^(image|video|audio)\//.test(type)) return reply(415, 'hanya foto, video, atau suara');
  const body = await request.arrayBuffer();
  if (body.byteLength > 20 * 1024 * 1024) return reply(413, 'terlalu besar');
  const name = `${uid}/${crypto.randomUUID()}`;
  // foto chat meminta masa simpan lewat X-Keep-Days (maks. 30 hari); tanpa header: suara 30 hari, lainnya 1 hari
  const keep = Math.min(Math.max(parseInt(request.headers.get('X-Keep-Days') || '0', 10) || 0, 0), 30);
  const days = keep || (type.startsWith('audio/') ? 30 : 1);
  await env.MEDIA.put(name, body, { expirationTtl: days * DAY / 1000, metadata: { type } });
  return Response.json({ url: `${url.origin}/media/${name}` });
}

// Hapus dokumen status yang sudah lewat 24 jam (dijalankan Cron Trigger)
async function cleanStatuses(env) {
  const sa = JSON.parse(env.SERVICE_ACCOUNT);
  const headers = { Authorization: `Bearer ${await accessToken(sa)}` };
  let page = '';
  do {
    const res = await fetch(`${firestore(sa)}/statuses?pageSize=300&pageToken=${page}`, { headers });
    if (!res.ok) return;
    const data = await res.json();
    for (const doc of data.documents || []) {
      const time = Date.parse(doc.fields?.time?.timestampValue || doc.updateTime);
      if (Date.now() - time < DAY) continue;
      await fetch(`https://firestore.googleapis.com/v1/${doc.name}?currentDocument.updateTime=${encodeURIComponent(doc.updateTime)}`,
        { method: 'DELETE', headers });
    }
    page = data.nextPageToken || '';
  } while (page);
}

// Hapus pesan lama di server. Aktif hanya bila variabel CLEAN_MESSAGES = on / test.
async function cleanMessages(env, when) {
  const mode = env.CLEAN_MESSAGES;
  if (mode !== 'test' && !(mode === 'on' && new Date(when).getUTCHours() === 20)) return;
  const sa = JSON.parse(env.SERVICE_ACCOUNT);
  const headers = { Authorization: `Bearer ${await accessToken(sa)}`, 'Content-Type': 'application/json' };
  const post = async (action, body) => {
    const res = await fetch(`${firestore(sa)}:${action}`, { method: 'POST', headers, body: JSON.stringify(body) });
    if (!res.ok) throw new Error(await res.text());
    return res.json();
  };
  const cutoff = new Date(Date.now() - 7 * DAY).toISOString();
  let cursor;
  for (let page = 0; page < 10; page++) {
    const rows = await post('runQuery', { structuredQuery: {
      from: [{ collectionId: 'messages', allDescendants: true }],
      where: { fieldFilter: { field: { fieldPath: 'time' }, op: 'LESS_THAN', value: { timestampValue: cutoff } } },
      orderBy: ['time', '__name__'].map((fieldPath) => ({ field: { fieldPath }, direction: 'ASCENDING' })),
      startAt: cursor, limit: 300,
    } });
    const docs = rows.filter((r) => r.document).map((r) => r.document);
    if (!docs.length) return;
    const stateOf = (doc) => {
      const chat = doc.name.split('/messages/')[0];
      const receiver = chat.split('/').pop().split('_').find((u) => u !== doc.fields.senderId?.stringValue);
      return `${chat}/state/${receiver}`;
    };
    const states = await post('batchGet', { documents: [...new Set(docs.map(stateOf))] });
    const readAt = new Map(states.filter((r) => r.found)
      .map((r) => [r.found.name, Date.parse(r.found.fields?.readAt?.timestampValue || 0)]));
    const doomed = docs.filter((doc) => {
      const time = Date.parse(doc.fields.time.timestampValue);
      const expires = Date.parse(doc.fields.expiresAt?.timestampValue) || time + 30 * DAY;
      return expires <= Date.now() || readAt.get(stateOf(doc)) >= time;
    });
    if (doomed.length) await post('commit', { writes: doomed.map((d) => ({ delete: d.name })) });
    const last = docs[docs.length - 1];
    cursor = { values: [last.fields.time, { referenceValue: last.name }], before: false };
    if (docs.length < 300) return;
  }
}

export default {
  async scheduled(event, env) {
    await cleanStatuses(env);
    await cleanMessages(env, event.scheduledTime);
  },

  async fetch(request, env) {
    const reply = (status, text) => new Response(text, { status });
    const url = new URL(request.url);
    if (url.pathname.startsWith('/media')) return media(request, env, url);
    if (request.method !== 'POST') return reply(200, 'ChattingKu push aktif');

    const auth = request.headers.get('Authorization') || '';
    const { chatId, messageId } = await request.json().catch(() => ({}));
    if (!/^[A-Za-z0-9]+_[A-Za-z0-9]+$/.test(chatId) || !/^[A-Za-z0-9]+$/.test(messageId)) {
      return reply(400, 'data tidak valid');
    }
    const sa = JSON.parse(env.SERVICE_ACCOUNT);
    const base = `https://firestore.googleapis.com/v1/projects/${sa.project_id}/databases/(default)/documents`;

    // Dibaca memakai token pengirim: Firestore yang memeriksa keaslian token dan hak aksesnya
    const res = await fetch(`${base}/chats/${chatId}/messages/${messageId}`, {
      headers: { Authorization: auth },
    });
    if (!res.ok) return reply(403, 'ditolak');
    const message = await res.json();

    const part = auth.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const uid = JSON.parse(atob(part)).user_id;
    const members = chatId.split('_');
    if (!members.includes(uid) || message.fields.senderId?.stringValue !== uid) return reply(403, 'ditolak');
    if (Date.now() - Date.parse(message.createTime) > 120000) return reply(410, 'pesan lama');
    const to = members.find((id) => id !== uid);

    const token = await accessToken(sa);
    const headers = { Authorization: `Bearer ${token}` };
    const get = async (path) => {
      const r = await fetch(base + path, { headers });
      return r.ok ? r.json() : null;
    };
    if (!(await get(`/users/${to}/friends/${uid}`))) return reply(403, 'bukan teman');
    const device = await get(`/tokens/${to}`);
    if (!device) return reply(404, 'penerima belum punya token');
    const sender = await get(`/users/${uid}`);

    const sent = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
      method: 'POST',
      headers: { ...headers, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        message: {
          token: device.fields.token.stringValue,
          data: {
            to,
            sender: uid, // "from" dilarang FCM sebagai nama data
            name: sender?.fields?.name?.stringValue || 'Pesan baru',
            text: (message.fields.text?.stringValue || '').slice(0, 200),
          },
          android: { priority: 'HIGH' },
        },
      }),
    });
    return reply(sent.status, await sent.text());
  },
};
