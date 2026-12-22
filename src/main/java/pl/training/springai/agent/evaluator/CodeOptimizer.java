package pl.training.springai.agent.evaluator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Collectors;

/**
 * Evaluator and optimizer: one call writes the code, another rates it, and the feedback goes into the next attempt.
 * The loop ends when the result is accepted or after MAX_ITERATIONS.
 */
@Component
public class CodeOptimizer {

    private static final Logger LOGGER = LoggerFactory.getLogger(CodeOptimizer.class);
    private static final int MAX_ITERATIONS = 3;
    private static final double ACCEPTANCE_THRESHOLD = 0.85;

    private static final String GENERATE_PROMPT = """
            You are an expert programmer. Write clean, efficient code that handles edge cases.
            Return only the code.""";

    private static final String EVALUATE_PROMPT = """
            You are a rigorous code reviewer. Rate how well the code solves the task, separately for each criterion:
            %s
            score is a number from 0.0 to 1.0, explanation is one sentence.
            feedback lists the most important improvements in 2-3 sentences.""".formatted(Arrays.stream(Criterion.values())
            .map(criterion -> "- " + criterion + ": " + criterion.description())
            .collect(Collectors.joining("\n")));

    private final ChatClient chatClient;

    public CodeOptimizer(OpenAiChatModel chatModel) {
        this.chatClient = ChatClient.create(chatModel);
    }

    public OptimizedCode optimize(String task) {
        var iterations = new ArrayList<OptimizedCode.Iteration>();
        for (int number = 1; number <= MAX_ITERATIONS; number++) {
            var code = iterations.isEmpty() ? generate(task) : improve(task, iterations.getLast());
            var evaluation = evaluate(task, code);
            var score = evaluation.weightedScore();
            // A high average is not enough: every criterion also has its own minimum
            var accepted = score >= ACCEPTANCE_THRESHOLD && evaluation.meetsMinimumScores();
            LOGGER.info("[OPTIMIZER] Iteration {}: score={}, accepted={}", number, score, accepted);
            iterations.add(new OptimizedCode.Iteration(number, code, score, accepted, evaluation));
            if (accepted) {
                break;
            }
        }
        // A later attempt may be worse, so without an accepted one take the best and not the last
        var best = iterations.getLast().accepted()
                ? iterations.getLast()
                : iterations.stream().max(Comparator.comparingDouble(OptimizedCode.Iteration::score)).orElseThrow();
        return new OptimizedCode(best.code(), best.score(), best.accepted(), iterations);
    }

    private String generate(String task) {
        return chatClient.prompt()
                .system(GENERATE_PROMPT)
                .user(task)
                .call()
                .content();
    }

    private String improve(String task, OptimizedCode.Iteration previous) {
        return chatClient.prompt()
                .system(GENERATE_PROMPT)
                .user("""
                        Task: %s

                        Current code:
                        %s

                        Improve the code according to this feedback: %s"""
                        .formatted(task, previous.code(), previous.evaluation().feedback()))
                .call()
                .content();
    }

    private Evaluation evaluate(String task, String code) {
        return chatClient.prompt()
                .system(EVALUATE_PROMPT)
                .user("Task: %s\n\nCode:\n%s".formatted(task, code))
                .call()
                .entity(Evaluation.class, ChatClient.EntityParamSpec::validateSchema);
    }

}
