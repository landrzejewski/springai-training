package pl.training.springai.agent.incubating;

import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.chatclient.ChatClientAgent;
import org.springframework.ai.agent.tools.AgentTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.training.springai.model.PromptRequest;
import pl.training.springai.tools.DateTime;

import java.util.Map;

/**
 * Agents built with the experimental {@code spring-ai-agent} library; its API may still change.
 */
@RestController
@RequestMapping("agents/incubating")
public class AgentApiController {

    private final Agent<String, TalkOutline> talkPlanner;
    private final Agent<String, String> coordinator;

    public AgentApiController(OpenAiChatModel chatModel) {
        this.talkPlanner = ChatClientAgent.of(ChatClient.builder(chatModel)
                .defaultSystem("You plan conference talks about Java and AI. Be specific and realistic.")
                .build(), TalkOutline.class);
        this.coordinator = createCoordinator(chatModel);
    }

    @PostMapping("outline")
    public Map<String, Object> outline(@RequestBody PromptRequest promptRequest) {
        var result = talkPlanner.result(promptRequest.userPromptText());
        return Map.of("output", result.output(), "usage", result.usage());
    }

    /**
     * Agents as tools: the coordinator decides which agent to call and in what order, so here the model controls the
     * flow.
     */
    @PostMapping("team")
    public Map<String, Object> team(@RequestBody PromptRequest promptRequest) {
        var result = coordinator.result(promptRequest.userPromptText());
        var conversation = result.messages().stream()
                .map(message -> message.getMessageType() + ": " + message.getText())
                .toList();
        return Map.of("output", result.output(), "conversation", conversation, "usage", result.usage());
    }

    private static Agent<String, String> createCoordinator(OpenAiChatModel chatModel) {
        Agent<String, String> researcher = ChatClientAgent.builder(ChatClient.builder(chatModel)
                        .defaultSystem("""
                                You are a researcher. Answer with short, factual bullet points.
                                Use the tools for anything related to the current date or time.""")
                        .defaultTools(new DateTime())
                        .defaultToolContext(Map.of("userId", "researcher-agent"))
                        .build())
                .name("researcher")
                .description("Collects facts about a topic and returns them as bullet points")
                .build();
        Agent<String, String> editor = ChatClientAgent.builder(ChatClient.builder(chatModel)
                        .defaultSystem("""
                                You are an editor. Rewrite the given text into a clear, friendly paragraph for beginners.
                                Keep every fact, add nothing.""")
                        .build())
                .name("editor")
                .description("Turns notes into a polished paragraph for beginners")
                .build();
        return ChatClientAgent.of(ChatClient.builder(chatModel)
                .defaultSystem("""
                        You coordinate a small team. First ask the researcher for facts, then give the researcher's notes
                        to the editor and return the editor's text as your answer.""")
                .defaultTools(AgentTools.asToolCallback(researcher), AgentTools.asToolCallback(editor))
                .build());
    }

}
