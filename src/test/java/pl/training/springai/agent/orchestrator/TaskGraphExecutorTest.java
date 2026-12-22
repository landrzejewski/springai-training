package pl.training.springai.agent.orchestrator;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class TaskGraphExecutorTest {

    @Test
    void passesResultsToDependentTasks() {
        var received = new ConcurrentHashMap<String, Map<String, String>>();
        var executor = new TaskGraphExecutor((task, outputs) -> {
            received.put(task.id(), outputs);
            return "output of " + task.id();
        });

        var results = executor.execute(List.of(task("c", "a", "b"), task("a"), task("b")));

        assertThat(results).allMatch(WorkerResult::completed).hasSize(3);
        assertThat(received.get("c")).containsOnly(Map.entry("a", "output of a"), Map.entry("b", "output of b"));
    }

    @Test
    void runsFailedTaskOnceAndSkipsItsDependents() {
        var attempts = new AtomicInteger();
        var executor = new TaskGraphExecutor((task, _) -> {
            if ("a".equals(task.id())) {
                attempts.incrementAndGet();
                throw new IllegalStateException("failure");
            }
            return "done";
        });

        var results = executor.execute(List.of(task("a"), task("b", "a"), task("c")));

        assertThat(attempts).hasValue(1);
        assertThat(results).extracting(WorkerResult::taskId, WorkerResult::status).containsExactlyInAnyOrder(
                tuple("a", WorkerResult.Status.FAILED),
                tuple("b", WorkerResult.Status.SKIPPED),
                tuple("c", WorkerResult.Status.COMPLETED));
    }

    @Test
    void skipsTasksInCycle() {
        var executor = new TaskGraphExecutor((_, _) -> "done");

        var results = executor.execute(List.of(task("a", "b"), task("b", "a")));

        assertThat(results).extracting(WorkerResult::status).containsOnly(WorkerResult.Status.SKIPPED).hasSize(2);
    }

    private static WorkerTask task(String id, String... dependencies) {
        return new WorkerTask(id, "task " + id, List.of(dependencies));
    }

}
