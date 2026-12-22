package pl.training.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.image.ImagePrompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import pl.training.springai.model.PromptRequest;

import java.util.Base64;

/**
 * Image generation and description of an image by a multimodal chat model.
 */
@RestController
public class ImageController {

    private final ImageModel imageModel;
    private final ChatClient chatClient;

    public ImageController(ImageModel imageModel, OpenAiChatModel chatModel) {
        this.imageModel = imageModel;
        this.chatClient = ChatClient.builder(chatModel).build();
    }

    @PostMapping("image-generation")
    public ResponseEntity<byte[]> imageGeneration(@RequestBody PromptRequest promptRequest) {
        var prompt = new ImagePrompt(promptRequest.userPromptText());
        var image = imageModel.call(prompt)
                .getResult()
                .getOutput()
                // The gateway returns the image inside the response (response-format: b64_json), not as a link
                .getB64Json();
        var bytes = Base64.getDecoder().decode(image);
        return ResponseEntity
                .ok()
                .header(HttpHeaders.CONTENT_TYPE, "image/png")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"image.png\"")
                .body(bytes);
    }

    @Value("classpath:image.jpg")
    private Resource image;

    @PostMapping("image-description")
    public String imageDescription(@RequestBody PromptRequest promptRequest) {
        return chatClient
                .prompt()
                .user(spec -> spec
                        .text(promptRequest.userPromptText())
                        // Media is a part of the user message, so the question and the image go together
                        .media(MediaType.IMAGE_JPEG, image)
                )
                .call()
                .content();
    }

}
