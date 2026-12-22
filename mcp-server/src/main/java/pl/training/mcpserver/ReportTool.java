package pl.training.mcpserver;

import io.modelcontextprotocol.spec.McpSchema.ElicitResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.ai.mcp.annotation.context.McpSyncRequestContext;
import org.springframework.stereotype.Component;

/**
 * Tool that talks to the client while it is running: logs, progress, questions to the user and calls to the client's
 * model.
 */
@Component
public class ReportTool {

    private static final ReportPreferences DEFAULT_PREFERENCES = new ReportPreferences("developers", true);

    @McpTool(name = "generateTrainingReport", title = "Generate a training report",
            description = "Generate a short report about a Spring AI topic, tailored to the audience",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    public String generateTrainingReport(
            McpSyncRequestContext context,
            @McpToolParam(description = "The topic of the report, e.g. RAG or tool calling", required = true) String topic) {
        context.info("Generating a report about " + topic);
        context.progress(progress -> progress.percentage(10).message("Collecting preferences"));
        var preferences = askForPreferences(context);
        context.progress(progress -> progress.percentage(50).message("Writing the summary"));
        var summary = writeSummary(context, topic, preferences);
        context.progress(progress -> progress.percentage(100).message("Done"));
        return "Report: %s (audience: %s)\n%s".formatted(topic, preferences.audience(), summary);
    }

    private ReportPreferences askForPreferences(McpSyncRequestContext context) {
        // Elicitation and sampling are optional client capabilities, so check them and have a fallback
        if (!context.elicitEnabled()) {
            return DEFAULT_PREFERENCES;
        }
        var answer = context.elicit(spec -> spec.message("Who is the report for, and should it contain code examples?"),
                ReportPreferences.class);
        if (answer.action() != ElicitResult.Action.ACCEPT || answer.structuredContent() == null) {
            context.warn("Preferences declined, using defaults");
            return DEFAULT_PREFERENCES;
        }
        return answer.structuredContent();
    }

    private String writeSummary(McpSyncRequestContext context, String topic, ReportPreferences preferences) {
        if (!context.sampleEnabled()) {
            return "(the client does not support sampling)";
        }
        var result = context.sample("Write three sentences about %s in Spring AI for %s%s.".formatted(topic,
                preferences.audience(), preferences.includeExamples() ? ", with one short code example" : ""));
        return result.content() instanceof TextContent text ? text.text() : "(the client returned no text)";
    }

    public record ReportPreferences(String audience, boolean includeExamples) {
    }

}
