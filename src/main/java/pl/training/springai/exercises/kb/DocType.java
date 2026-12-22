package pl.training.springai.exercises.kb;

public enum DocType {

    TERMS, RETURNS, SHIPPING, FAQ;

    // The vector_store table also holds books and company documents, this filter selects the knowledge base
    public static final String KNOWLEDGE_BASE_FILTER = "docType in ['TERMS', 'RETURNS', 'SHIPPING', 'FAQ']";

}
