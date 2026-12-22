package pl.training.mcpserver;

import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpComplete;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Prompt template offered by the server. The client fetches it and sends it to its own model.
 */
@Component
public class CodeReviewPrompt {

    private static final List<String> LANGUAGES = List.of("go", "java", "javascript", "kotlin", "python", "rust", "typescript");

    @McpPrompt(name = "code-review", title = "Code review",
            description = "Review a piece of code for bugs, readability and security issues")
    public GetPromptResult codeReview(
            @McpArg(name = "language", description = "Programming language of the code", required = true) String language,
            @McpArg(name = "code", description = "The code to review", required = true) String code) {
        var text = """
                You are a senior %s developer. Review the code below. List concrete problems ordered by
                severity (bugs, security, readability), each with a suggested fix. Be concise.

                ```%s
                %s
                ```""".formatted(language, language, code);
        return new GetPromptResult("Code review in " + language,
                List.of(new PromptMessage(Role.USER, new TextContent(text))));
    }

    /**
     * Suggestions shown while the user fills in the arguments of the prompt; here only languages make sense.
     */
    @McpComplete(prompt = "code-review")
    public List<String> completeLanguage(String prefix) {
        return LANGUAGES.stream()
                .filter(language -> language.startsWith(prefix.toLowerCase(Locale.ROOT)))
                .toList();
    }

}
