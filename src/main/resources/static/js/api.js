async function errorMessage(response) {
    const fallback = `Request failed (${response.status})`;
    try {
        const body = await response.json();
        return typeof body?.detail === 'string' && body.detail.trim() ? body.detail : fallback;
    } catch {
        return fallback;
    }
}

async function request(path, options = {}) {
    const response = await fetch(path, options);
    if (!response.ok) throw new Error(await errorMessage(response));
    return response.json();
}

const send = (method, body) => ({method, headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)});
const json = body => send('POST', body);
const conversations = id => `/api/conversations?${new URLSearchParams({knowledgeBaseId: id})}`;
const receipt = id => `/api/receipts/${encodeURIComponent(id)}`;
const present = filter => Object.fromEntries(Object.entries(filter).filter(([, value]) => value));
export const api = {
    knowledgeBases: () => request('/api/knowledge-bases'),
    createKnowledgeBase: name => request('/api/knowledge-bases', json({name})),
    conversations: id => request(conversations(id)),
    createConversation: (id, title) => request(conversations(id), json({title})),
    messages: id => request(`/api/conversations/${encodeURIComponent(id)}/messages`),
    upload: data => request('/api/documents/upload', {method: 'POST', body: data}),
    ingestion: documentId => request(`/api/documents/${encodeURIComponent(documentId)}/ingestion`),
    receipts: filter => request(`/api/receipts?${new URLSearchParams(present(filter))}`),
    receipt: id => request(receipt(id)),
    receiptCategories: () => request('/api/receipts/categories'),
    correctReceipt: (id, body) => request(receipt(id), send('PUT', body)),
    changeReceiptCategory: (id, lineNumber, categoryCode) => request(`${receipt(id)}/line-items/${lineNumber}/category`, send('PUT', {categoryCode})),
    confirmReceiptDuplicate: id => request(`${receipt(id)}/duplicate/confirm`, {method: 'POST'}),
    dismissReceiptDuplicate: id => request(`${receipt(id)}/duplicate/dismiss`, {method: 'POST'})
};
