export function connectChat({onStatus, onAnswer, onError}) {
    if (!window.StompJs) {
        onStatus(false);
        onError('Chat library unavailable. Reload to retry.');
        return null;
    }
    const url = new URL('/ws', location.href);
    url.protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const client = new window.StompJs.Client({
        brokerURL: url.href, reconnectDelay: 5000, debug: () => {
        }
    });
    client.onConnect = () => {
        client.subscribe('/topic/chat', message => {
            try {
                const data = JSON.parse(message.body);
                if (data.conversationId == null || typeof data.answer !== 'string') throw new Error('Invalid chat response');
                onAnswer(String(data.conversationId), data.answer);
            } catch (error) {
                onError('Received an invalid or unscoped chat response.');
                console.error(error);
            }
        });
        onStatus(true);
    };
    client.onWebSocketClose = client.onDisconnect = () => onStatus(false);
    client.onStompError = () => {
        onStatus(false);
        onError('Chat server reported an error.');
    };
    client.activate();
    return {
        send(conversationId, question) {
            if (!client.connected) throw new Error('Disconnected');
            client.publish({destination: '/app/chat.ask', body: JSON.stringify({conversationId, question})});
        }
    };
}
