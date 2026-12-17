// Shared UI and action guards. Unknown readiness is not proof of an empty collection.
export const validation = {
    canUpload: s => Boolean(s.kb && !s.uploading && !s.creating),
    canCreateConversation: s => Boolean(s.kb && !s.creating && !s.uploading && s.kb.readyDocumentCount !== 0),
    canSend: (s, question) => Boolean(s.kb && s.conversation && s.kb.readyDocumentCount !== 0 && s.connected && !s.loading && !s.pending.has(String(s.conversation.id)) && question.trim()),
    fileError(file, maxBytes = 0) {
        if (!file) return 'Choose a PDF, JPEG or PNG file.';
        if (!/\.(pdf|jpe?g|png)$/i.test(file.name) || (file.type && !['application/pdf', 'image/jpeg', 'image/png', 'application/octet-stream'].includes(file.type))) return 'Choose a PDF, JPEG or PNG file.';
        if (!file.size) return 'The file is empty.';
        if (maxBytes > 0 && file.size > maxBytes) return `File exceeds the ${maxBytes} byte upload limit.`;
        return '';
    }
};
