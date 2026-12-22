package pl.training.springai.agent.orchestrator;

import java.util.List;

public record ProjectResult(List<WorkerTask> plan, List<WorkerResult> workerResults, String result) {
}
