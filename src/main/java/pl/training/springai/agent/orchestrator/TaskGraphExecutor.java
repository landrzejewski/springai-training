package pl.training.springai.agent.orchestrator;

import io.micrometer.context.ContextExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.BiFunction;

/**
 * Runs tasks in waves: all tasks whose dependencies are completed run in parallel, then the next wave is selected.
 */
final class TaskGraphExecutor {

    private static final Logger LOGGER = LoggerFactory.getLogger(TaskGraphExecutor.class);

    private final BiFunction<WorkerTask, Map<String, String>, String> worker;

    TaskGraphExecutor(BiFunction<WorkerTask, Map<String, String>, String> worker) {
        this.worker = worker;
    }

    List<WorkerResult> execute(List<WorkerTask> tasks) {
        var pending = new ArrayList<>(tasks);
        var results = new LinkedHashMap<String, WorkerResult>();
        try (var executor = ContextExecutorService.wrap(Executors.newVirtualThreadPerTaskExecutor())) {
            while (!pending.isEmpty()) {
                var ready = pending.stream().filter(task -> isReady(task, results)).toList();
                // Nothing can start any more: a dependency has failed, does not exist or is part of a cycle
                if (ready.isEmpty()) {
                    break;
                }
                pending.removeAll(ready);
                ready.stream()
                        // The first toList() starts all tasks before any join(); a single lazy stream would run them
                        // one by one
                        .map(task -> CompletableFuture.supplyAsync(() -> run(task, dependencyOutputs(task, results)), executor))
                        .toList()
                        .stream()
                        .map(CompletableFuture::join)
                        .toList()
                        .forEach(result -> results.put(result.taskId(), result));
            }
        }
        // Report the tasks that never ran, so the integrator can name what is missing
        pending.forEach(task -> results.put(task.id(), WorkerResult.skipped(task.id())));
        return List.copyOf(results.values());
    }

    private static boolean isReady(WorkerTask task, Map<String, WorkerResult> results) {
        return task.dependencies().stream()
                .allMatch(id -> results.containsKey(id) && results.get(id).completed());
    }

    private static Map<String, String> dependencyOutputs(WorkerTask task, Map<String, WorkerResult> results) {
        var outputs = new LinkedHashMap<String, String>();
        task.dependencies().forEach(id -> outputs.put(id, results.get(id).output()));
        return outputs;
    }

    private WorkerResult run(WorkerTask task, Map<String, String> dependencyOutputs) {
        var start = System.nanoTime();
        try {
            var output = worker.apply(task, dependencyOutputs);
            return result(task, WorkerResult.Status.COMPLETED, output, start);
        } catch (RuntimeException exception) {
            // One failed task does not stop the independent ones
            LOGGER.warn("[ORCHESTRATOR] Task {} failed", task.id(), exception);
            return result(task, WorkerResult.Status.FAILED, exception.getMessage(), start);
        }
    }

    private static WorkerResult result(WorkerTask task, WorkerResult.Status status, String output, long start) {
        var durationMs = (System.nanoTime() - start) / 1_000_000;
        LOGGER.info("[ORCHESTRATOR] Task {} {} in {} ms", task.id(), status, durationMs);
        return new WorkerResult(task.id(), status, output, durationMs);
    }

}
