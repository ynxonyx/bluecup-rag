const BASE = 'http://localhost:8080';

async function request(path, options) {
  const res = await fetch(`${BASE}${path}`, options);
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || 'request failed');
  return data;
}

export async function listDocuments() {
  const data = await request('/api/v1/documents');
  return data.documents || [];
}

export async function uploadDocument(filename, content) {
  return request('/api/v1/documents', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ filename, content }),
  });
}

export async function getDocument(id) {
  return request(`/api/v1/documents/${id}`);
}

export async function updateDocument(id, filename, content) {
  return request(`/api/v1/documents/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ filename, content }),
  });
}

export async function deleteDocument(id) {
  return request(`/api/v1/documents/${id}`, { method: 'DELETE' });
}

export async function listConversations() {
  const data = await request('/api/v1/conversations');
  return data.conversations || [];
}

export async function getConversationMessages(id) {
  const data = await request(`/api/v1/conversations/${id}/messages`);
  return data.messages || [];
}

export async function deleteConversation(id) {
  return request(`/api/v1/conversations/${id}`, { method: 'DELETE' });
}

export async function query(question, conversationId) {
  const body = { question };
  if (conversationId != null) body.conversationId = conversationId;
  return request('/api/v1/query', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
}

export async function streamQuery(question, conversationId, { onMeta, onDelta, onDone } = {}) {
  const body = { question, stream: true };
  if (conversationId != null) body.conversationId = conversationId;
  const res = await fetch(`${BASE}/api/v1/query`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
    body: JSON.stringify(body),
  });
  if (!res.ok) {
    const data = await res.json().catch(() => ({}));
    throw new Error(data.error || 'query failed');
  }
  if (!res.body) throw new Error('stream not supported');

  const reader = res.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';
  let finished = false;

  function handleBlock(block) {
    for (const rawLine of block.split(/\r?\n/)) {
      if (!rawLine.startsWith('data:')) continue;
      const payload = rawLine.slice(5).trim();
      if (!payload) continue;
      let event;
      try {
        event = JSON.parse(payload);
      } catch {
        continue;
      }
      if (event.type === 'meta') {
        onMeta?.(event);
      } else if (event.type === 'delta') {
        onDelta?.(event.content || '');
      } else if (event.type === 'done') {
        finished = true;
        onDone?.(event);
      } else if (event.type === 'error') {
        throw new Error(event.error || 'query failed');
      }
    }
  }

  while (!finished) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    let sep;
    while (!finished && (sep = buffer.indexOf('\n\n')) !== -1) {
      const block = buffer.slice(0, sep);
      buffer = buffer.slice(sep + 2);
      handleBlock(block);
    }
  }
  if (!finished && buffer.trim()) {
    buffer += decoder.decode();
    handleBlock(buffer);
  }
}
