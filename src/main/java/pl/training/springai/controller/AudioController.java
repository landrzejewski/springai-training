package pl.training.springai.controller;

import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.audio.tts.TextToSpeechModel;
import org.springframework.ai.audio.tts.TextToSpeechPrompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import pl.training.springai.model.PromptRequest;

/**
 * Speech synthesis and transcription. Models, voice and format are configured in application.yml, so the code depends
 * only on the portable interfaces.
 */
@RestController
public class AudioController {

    private final TextToSpeechModel textToSpeechModel;
    private final TranscriptionModel transcriptionModel;

    public AudioController(TextToSpeechModel textToSpeechModel, TranscriptionModel transcriptionModel) {
        this.textToSpeechModel = textToSpeechModel;
        this.transcriptionModel = transcriptionModel;
    }

    @PostMapping("text-to-speech")
    public ResponseEntity<byte[]> textToSpeech(@RequestBody PromptRequest promptRequest) {
        var prompt = new TextToSpeechPrompt(promptRequest.userPromptText());
        var bytes = textToSpeechModel.call(prompt)
                .getResult()
                .getOutput();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "audio/mpeg")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audio.mp3\"")
                .body(bytes);
    }

    @Value("classpath:audio.mp3")
    private Resource audio;

    @PostMapping("audio-transcription")
    public String audioTranscription() {
        var prompt = new AudioTranscriptionPrompt(audio);
        return transcriptionModel
                .call(prompt)
                .getResult()
                .getOutput();
    }

}
