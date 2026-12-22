package pl.training.springai.agent.orchestrator;

public record WorkerResult(String taskId, Status status, String output, long durationMs) {

    public enum Status {
        COMPLETED, FAILED, SKIPPED
    }

    static WorkerResult skipped(String taskId) {
        return new WorkerResult(taskId, Status.SKIPPED, "Unsatisfied dependencies", 0);
    }

    boolean completed() {
        return status == Status.COMPLETED;
    }

}
