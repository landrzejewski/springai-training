package pl.training.springai.agent.chain;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Prompt chaining: a hard task is split into simple steps, each with its own prompt and a structured result.
 * Slower than a single call, but every step is easier for the model and can be checked separately.
 */
@Component
public class CodeReviewChain {

    private static final String ANALYZE_PROMPT = """
            You are a code analysis expert. Identify code smells, potential bugs, unhandled edge cases,
            violations of design principles and performance concerns in the given code.
            Return at most 5 findings, the most important first. Each finding must be specific.""";

    private static final String IMPROVE_PROMPT = """
            You are a software improvement expert. For each finding suggest one concrete change that fixes it.
            Describe exact changes, not general advice.""";

    private static final String REFACTOR_PROMPT = """
            You are a refactoring expert. Apply the suggested improvements to the code.
            Return the complete refactored code, which must compile, and a summary of the changes in at most 3 sentences.""";

    private final ChatClient chatClient;
    private final Chain<String, CodeReview> chain;

    public CodeReviewChain(OpenAiChatModel chatModel) {
        this.chatClient = ChatClient.create(chatModel);
        this.chain = Chain.<String>start()
                .then("analyze", this::analyze)
                .then("improve", this::improve)
                .then("refactor", this::refactor);
    }

    public CodeReview review(String code) {
        return chain.execute(code);
    }

    private Analysis analyze(String code) {
        var findings = ask(ANALYZE_PROMPT, code, Findings.class);
        return new Analysis(code, findings.findings());
    }

    private Improvement improve(Analysis analysis) {
        var suggestions = ask(IMPROVE_PROMPT, """
                Code:
                %s

                Findings:
                %s""".formatted(analysis.code(), bulletList(analysis.findings())), Suggestions.class);
        return new Improvement(analysis, suggestions.suggestions());
    }

    private CodeReview refactor(Improvement improvement) {
        var analysis = improvement.analysis();
        var refactoring = ask(REFACTOR_PROMPT, """
                Code:
                %s

                Improvements to apply:
                %s""".formatted(analysis.code(), bulletList(improvement.suggestions())), Refactoring.class);
        return new CodeReview(analysis.findings(), improvement.suggestions(), refactoring.code(), refactoring.summary());
    }

    private <T> T ask(String systemPrompt, String userText, Class<T> responseType) {
        return chatClient.prompt()
                .system(systemPrompt)
                .user(userText)
                .call()
                .entity(responseType, ChatClient.EntityParamSpec::validateSchema);
    }

    private static String bulletList(List<String> items) {
        return "- " + String.join("\n- ", items);
    }

    private record Findings(List<String> findings) {
    }

    private record Suggestions(List<String> suggestions) {
    }

    private record Refactoring(String code, String summary) {
    }

    // Data passed between the steps; the source code goes along, because every step needs it
    private record Analysis(String code, List<String> findings) {
    }

    private record Improvement(Analysis analysis, List<String> suggestions) {
    }

}
