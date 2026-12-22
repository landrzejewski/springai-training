package pl.training.springai.controller;

import org.junit.jupiter.api.Test;
import pl.training.springai.model.TranslationResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class KeyValueTranslationConverterTest {

    private final KeyValueTranslationConverter converter = new KeyValueTranslationConverter();

    @Test
    void readsValuesContainingColons() {
        var result = converter.convert("""
                translatedText: Note: the parcel is late
                sourceLanguage: Polish
                targetLanguage: English
                """);

        assertThat(result).isEqualTo(new TranslationResult("Note: the parcel is late", "Polish", "English"));
    }

    @Test
    void rejectsResponseWithoutTranslation() {
        assertThatIllegalStateException().isThrownBy(() -> converter.convert("I cannot translate this"));
    }

}
