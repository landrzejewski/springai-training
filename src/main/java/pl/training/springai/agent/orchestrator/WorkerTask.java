package pl.training.springai.agent.orchestrator;

import java.util.List;

public record WorkerTask(String id, String description, List<String> dependencies) {

    public WorkerTask {
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
    }

}
