package pl.training.springai.advisor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.UsageAccumulator;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.GuardrailRefusal;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.advisor.SessionTurnAdvisor;

import java.util.ArrayList;
import java.util.List;

/**
 * Repeats the call until a judge rates the answer high enough or the attempts run out, then returns the best answer.
 * Only {@code CallAdvisor} is implemented, so the advisor is skipped for {@code .stream()} calls.
 */
public class SelfRefineAdvisor implements CallAdvisor {

    public static final String EVALUATIONS_CONTEXT_KEY = "self-refine.evaluations";
    // Inside the session turn, so rejected attempts are not saved as separate turns, and outside the tool loop,
    // so the judge sees the final answer and not intermediate tool calls
    public static final int ORDER = SessionTurnAdvisor.DEFAULT_ORDER + 50;

    private static final Logger LOGGER = LoggerFactory.getLogger(SelfRefineAdvisor.class);

    private static final String JUDGE_PROMPT = """
            You are a strict reviewer. Rate how well the ANSWER satisfies the QUESTION on a scale
            from 1 (useless) to 5 (complete, correct and concise). Give short, actionable feedback.""";

    private final ChatClient judge;
    private final int successRating;
    private final int maxAttempts;

    public SelfRefineAdvisor(ChatModel judgeModel, int successRating, int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be greater than zero");
        }
        this.judge = ChatClient.create(judgeModel);
        this.successRating = successRating;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        var question = request.prompt().getUserMessage().getText();
        // Sums the tokens of all attempts, otherwise the response would report only the last one
        var usage = new UsageAccumulator();
        var evaluations = new ArrayList<Evaluation>();
        var currentRequest = request;
        ChatClientResponse bestResponse = null;
        var bestRating = Integer.MIN_VALUE;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            // A chain can be walked only once; copy(this) creates a new one with the advisors that follow this advisor
            var response = chain.copy(this).nextCall(currentRequest);
            usage.addRoundResponse(response.chatResponse());
            // A refusal from a guardrail is final, there is no point in improving it
            if (response.chatResponse() == null || GuardrailRefusal.isRefusal(response.chatResponse())) {
                bestResponse = response;
                break;
            }
            var answer = AdvisorResponses.text(response);
            var evaluation = evaluate(question, answer);
            evaluations.add(evaluation);
            LOGGER.info("Self-refine attempt {}: rating {} - {}", attempt, evaluation.rating(), evaluation.feedback());
            if (evaluation.rating() > bestRating) {
                bestRating = evaluation.rating();
                bestResponse = response;
            }
            if (evaluation.rating() >= successRating) {
                break;
            }
            // Built from the original request, so the prompt does not grow with each attempt
            currentRequest = withFeedback(request, answer, evaluation);
        }
        return usage.applyAccumulatedUsage(bestResponse.mutate()
                .context(EVALUATIONS_CONTEXT_KEY, List.copyOf(evaluations))
                .build());
    }

    private Evaluation evaluate(String question, String answer) {
        return judge.prompt()
                .system(JUDGE_PROMPT)
                .user("QUESTION:\n%s\n\nANSWER:\n%s".formatted(question, answer))
                .options(ChatOptions.builder().temperature(0.0))
                .call()
                .entity(Evaluation.class, ChatClient.EntityParamSpec::validateSchema);
    }

    private ChatClientRequest withFeedback(ChatClientRequest request, String answer, Evaluation evaluation) {
        var messages = new ArrayList<Message>(request.prompt().getInstructions());
        messages.add(new AssistantMessage(answer));
        messages.add(new UserMessage("""
                A reviewer rated your answer %d/5 with this feedback: %s
                Write an improved answer to my original question. Reply with the answer only."""
                .formatted(evaluation.rating(), evaluation.feedback())));
        return request.mutate()
                .prompt(new Prompt(messages, request.prompt().getOptions()))
                .build();
    }

    @Override
    public String getName() {
        return getClass().getSimpleName();
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    public record Evaluation(int rating, String feedback) {
    }

}
