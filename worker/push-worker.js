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

export default {
  async fetch(request, env) {
    const reply = (status, text) => new Response(text, { status });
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
          notification: {
            title: sender?.fields?.name?.stringValue || 'Pesan baru',
            body: (message.fields.text?.stringValue || '').slice(0, 200),
          },
          data: {
            to,
            from: uid,
            name: sender?.fields?.name?.stringValue || 'Pesan baru',
            text: (message.fields.text?.stringValue || '').slice(0, 200),
          },
          android: { priority: 'HIGH', notification: { channel_id: 'chat_messages', tag: uid } },
        },
      }),
    });
    return reply(sent.status, await sent.text());
  },
};
