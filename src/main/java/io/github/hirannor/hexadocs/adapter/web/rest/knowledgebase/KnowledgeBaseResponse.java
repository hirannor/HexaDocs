package io.github.hirannor.hexadocs.adapter.web.rest.knowledgebase;

public class KnowledgeBaseResponse {
    private String id;
    private String name;
    private long readyDocumentCount;

    public KnowledgeBaseResponse(String id, String name, long readyDocumentCount) {
        this.id = id;
        this.name = name;
        this.readyDocumentCount = readyDocumentCount;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getReadyDocumentCount() {
        return readyDocumentCount;
    }

    public void setReadyDocumentCount(long readyDocumentCount) {
        this.readyDocumentCount = readyDocumentCount;
    }
}
