package com.smarthome.ai.common.constant;

import java.util.Set;

public final class KnowledgeConstants {

    public static final String DEFAULT_TENANT_ID = "local";
    public static final String DEFAULT_PERSONA = "home";
    public static final String DEFAULT_KB_NAME = "默认知识库";
    public static final long LOCAL_USER_ID = 1L;

    public static final String EMBEDDING_MODEL = "embedding-2";
    public static final String EMBEDDING_VERSION = "embedding-2-v1";

    public static final String STATUS_UPLOADED = "UPLOADED";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_READY = "READY";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_DELETED = "DELETED";

    public static final String TASK_INGEST = "INGEST";
    public static final String TASK_DELETE = "DELETE";
    public static final String TASK_REINDEX = "REINDEX";

    public static final String TASK_STATUS_PENDING = "PENDING";
    public static final String TASK_STATUS_PROCESSING = "PROCESSING";
    public static final String TASK_STATUS_DONE = "DONE";
    public static final String TASK_STATUS_FAILED = "FAILED";
    public static final String TASK_STATUS_CANCELED = "CANCELED";

    public static final int TASK_MAX_ATTEMPTS = 5;
    public static final int TASK_BACKOFF_BASE_SECONDS = 10;
    public static final int TASK_BACKOFF_MAX_SECONDS = 300;

    public static final String STORAGE_TYPE_LOCAL = "LOCAL";
    public static final String SOURCE_TYPE_UPLOAD = "UPLOAD";
    public static final String VECTOR_ID_PREFIX = "chunk:";
    public static final String VECTOR_INDEX_NAME = "smart_home_knowledge";
    public static final String VECTOR_PREFIX = "knowledge:";

    public static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("pdf", "doc", "docx", "md", "markdown", "txt");

    private KnowledgeConstants() {
    }
}
