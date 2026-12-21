const BASE = 'http://localhost:8080';

export async function uploadDocument(filename, content) {
  const res = await fetch(`${BASE}/api/v1/documents`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ filename, content }),
  });
  if (!res.ok) throw new Error((await res.json()).error || 'upload failed');
  return res.json();
}

export async function query(question) {
  const res = await fetch(`${BASE}/api/v1/query`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ question }),
  });
  if (!res.ok) throw new Error((await res.json()).error || 'query failed');
  return res.json();
}
