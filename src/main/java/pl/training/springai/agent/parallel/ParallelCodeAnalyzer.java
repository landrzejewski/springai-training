package pl.training.springai.agent.parallel;

import io.micrometer.context.ContextExecutorService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

/**
 * Parallelization: independent aspects are analyzed at the same time, each with a focused prompt.
 * The total time is close to that of the slowest call, not to the sum of all calls.
 */
@Component
public class ParallelCodeAnalyzer {

    private static final String SYSTEM_PROMPT = """
            You are a code reviewer responsible for one aspect only: %s.
            Focus on: %s. Ignore everything else.
            score is a number from 0.0 (very poor) to 1.0 (excellent).
            Return at most 3 issues and at most 3 suggestions, one sentence each.""";

    private final ChatClient chatClient;

    public ParallelCodeAnalyzer(OpenAiChatModel chatModel) {
        this.chatClient = ChatClient.create(chatModel);
    }

    public CodeAnalysisReport analyze(CodeAnalysisRequest request) {
        var start = System.nanoTime();
        var futures = new EnumMap<Aspect, CompletableFuture<AspectAnalysis>>(Aspect.class);
        var analyses = new EnumMap<Aspect, AspectAnalysis>(Aspect.class);
        // wrap() passes the observation context to the virtual threads, otherwise the calls would drop out of the
        // request trace
        try (var executor = ContextExecutorService.wrap(Executors.newVirtualThreadPerTaskExecutor())) {
            for (var aspect : Aspect.values()) {
                futures.put(aspect, CompletableFuture.supplyAsync(() -> analyze(aspect, request), executor));
            }
            futures.forEach((aspect, future) -> analyses.put(aspect, future.join()));
        }
        return new CodeAnalysisReport(analyses, overallScore(analyses), (System.nanoTime() - start) / 1_000_000);
    }

    private AspectAnalysis analyze(Aspect aspect, CodeAnalysisRequest request) {
        return chatClient.prompt()
                .system(SYSTEM_PROMPT.formatted(aspect, aspect.scope()))
                .user("""
                        Language: %s
                        Context: %s

                        Code:
                        %s""".formatted(request.language(), request.context(), request.sourceCode()))
                .call()
                .entity(AspectAnalysis.class, ChatClient.EntityParamSpec::validateSchema);
    }

    /**
     * The final score is calculated in code, not by the model, so it is repeatable.
     */
    static double overallScore(Map<Aspect, AspectAnalysis> analyses) {
        return analyses.entrySet().stream()
                .mapToDouble(entry -> entry.getKey().weight() * entry.getValue().score())
                .sum();
    }

}
