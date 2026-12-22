package pl.training.springai.agent.parallel;

public enum Aspect {

    QUALITY(0.40, "code smells, naming, readability, structure and adherence to coding standards"),
    SECURITY(0.35, "injection, authentication and authorization, data exposure, hardcoded secrets and input validation"),
    PERFORMANCE(0.25, "time complexity, memory usage, I/O bottlenecks, N+1 queries, caching and resource leaks");

    private final double weight;
    private final String scope;

    Aspect(double weight, String scope) {
        this.weight = weight;
        this.scope = scope;
    }

    public double weight() {
        return weight;
    }

    public String scope() {
        return scope;
    }

}
