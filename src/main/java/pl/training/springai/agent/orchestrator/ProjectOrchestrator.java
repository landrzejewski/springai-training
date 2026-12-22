package pl.training.springai.agent.orchestrator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Orchestrator and workers: unlike in a chain, the steps are not known in advance. The model plans the tasks, workers
 * execute them and the last call merges the results.
 */
@Component
public class ProjectOrchestrator {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProjectOrchestrator.class);
    private static final int MAX_TASKS = 4;

    private static final String PLAN_PROMPT = """
            You are a project manager. Break the request down into at most %d specific, actionable tasks.
            - id: a unique short identifier, e.g. task-1
            - description: what has to be done, including all requirements the worker needs to know
            - dependencies: ids of the tasks whose results this task needs, an empty list if none
            Tasks without mutual dependencies run in parallel. Dependencies must not form a cycle.""".formatted(MAX_TASKS);

    private static final String WORKER_PROMPT = """
            You are a skilled software developer. Execute only your task and return its complete result.
            Respect the constraints and the language of the project request.
            Stay consistent with the results of the tasks it depends on. Be concise.""";

    private static final String INTEGRATE_PROMPT = """
            You are a project integrator. Merge the results of the workers into one coherent answer to the original request.
            Remove duplicates, resolve inconsistencies and name anything that is missing.""";

    private final ChatClient chatClient;

    public ProjectOrchestrator(OpenAiChatModel chatModel) {
        this.chatClient = ChatClient.create(chatModel);
    }

    public ProjectResult execute(String request) {
        var plan = plan(request);
        LOGGER.info("[ORCHESTRATOR] Plan: {}", plan);
        var workerResults = new TaskGraphExecutor((task, dependencyOutputs) -> work(request, task, dependencyOutputs)).execute(plan);
        return new ProjectResult(plan, workerResults, integrate(request, workerResults));
    }

    private List<WorkerTask> plan(String request) {
        var plan = chatClient.prompt()
                .system(PLAN_PROMPT)
                .user(request)
                .call()
                .entity(Plan.class, ChatClient.EntityParamSpec::validateSchema);
        // The limit from the prompt is only a request to the model, so it is enforced in code too
        return plan.tasks().stream().limit(MAX_TASKS).toList();
    }

    private String work(String request, WorkerTask task, Map<String, String> dependencyOutputs) {
        var context = dependencyOutputs.entrySet().stream()
                .map(entry -> "Result of %s:\n%s".formatted(entry.getKey(), entry.getValue()))
                .collect(Collectors.joining("\n\n"));
        return chatClient.prompt()
                .system(WORKER_PROMPT)
                // Workers get the original request too, otherwise they miss constraints that the plan did not repeat
                .user("Project request: %s\n\nYour task: %s\n\n%s".formatted(request, task.description(), context))
                .call()
                .content();
    }

    private String integrate(String request, List<WorkerResult> workerResults) {
        var outputs = workerResults.stream()
                .map(result -> "%s (%s):\n%s".formatted(result.taskId(), result.status(), result.output()))
                .collect(Collectors.joining("\n\n"));
        return chatClient.prompt()
                .system(INTEGRATE_PROMPT)
                .user("Original request: %s\n\nWorker results:\n%s".formatted(request, outputs))
                .call()
                .content();
    }

    private record Plan(List<WorkerTask> tasks) {
    }

}
