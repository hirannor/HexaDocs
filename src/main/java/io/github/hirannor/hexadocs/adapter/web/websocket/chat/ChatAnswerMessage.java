package io.github.hirannor.hexadocs.adapter.web.websocket.chat;

public class ChatAnswerMessage {
    private String conversationId;
    private String answer;

    public ChatAnswerMessage(final String conversationId, final String answer) {
        this.conversationId = conversationId;
        this.answer = answer;
    }

    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(final String conversationId) {
        this.conversationId = conversationId;
    }

    public String getAnswer() {
        return answer;
    }


    public void setAnswer(final String answer) {
        this.answer = answer;
    }
}
