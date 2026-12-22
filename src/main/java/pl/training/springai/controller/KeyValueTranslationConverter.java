package pl.training.springai.controller;

import org.springframework.ai.converter.StructuredOutputConverter;
import org.springframework.ai.converter.ThinkingTagCleaner;
import pl.training.springai.model.TranslationResult;

import java.util.HashMap;

/**
 * Custom converter with a simple line format, which small models follow more reliably than JSON.
 */
class KeyValueTranslationConverter implements StructuredOutputConverter<TranslationResult> {

    private final ThinkingTagCleaner cleaner = new ThinkingTagCleaner();

    @Override
    public String getFormat() {
        return """
                Respond with exactly three lines and nothing else:
                translatedText: <the translation>
                sourceLanguage: <the language of the original text>
                targetLanguage: <the language of the translation>
                """;
    }

    @Override
    public TranslationResult convert(String source) {
        var values = new HashMap<String, String>();
        cleaner.clean(source).lines().forEach(line -> {
            // Only the first colon separates the key, the value may contain more of them
            var separator = line.indexOf(':');
            if (separator > 0) {
                values.put(line.substring(0, separator).trim(), line.substring(separator + 1).trim());
            }
        });
        if (!values.containsKey("translatedText")) {
            throw new IllegalStateException("The model did not return a translation: " + source);
        }
        return new TranslationResult(values.get("translatedText"), values.get("sourceLanguage"), values.get("targetLanguage"));
    }

}
