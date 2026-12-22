package pl.training.springai.exercises.support;

import pl.training.springai.exercises.kb.DocType;

public record SupportOptions(int topK, double threshold, DocType docType, boolean allowEmptyContext,
                             boolean compressQuery, Integer maxPerSource) {

    public static final int DEFAULT_TOP_K = 5;
    public static final double DEFAULT_THRESHOLD = 0.3;

    public static SupportOptions defaults() {
        return new SupportOptions(DEFAULT_TOP_K, DEFAULT_THRESHOLD, null, false, true, null);
    }

}
