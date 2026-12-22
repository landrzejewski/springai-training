package pl.training.springai.exercises.kb;

/**
 * Ćwiczenie 4: rodzaj dokumentu w bazie wiedzy sklepu, zapisywany w metadanej {@code docType}.
 */
public enum DocType {

    TERMS, RETURNS, SHIPPING, FAQ;

    /**
     * Wyrażenie filtra wybierające wyłącznie fragmenty bazy wiedzy sklepu (bez książek z /init-pgvector
     * i dokumentów z endpointu /ingest, które leżą w tej samej tabeli vector_store).
     */
    public static final String KNOWLEDGE_BASE_FILTER = "docType in ['TERMS', 'RETURNS', 'SHIPPING', 'FAQ']";

}
