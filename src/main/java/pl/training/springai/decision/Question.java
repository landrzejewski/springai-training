package pl.training.springai.decision;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Question(String type, String instructions, Object criteria) {

    public static Question choice(String instructions, Map<String, String> options) {
        return new Question("choice", instructions, options);
    }

    public static Question yesNo(String instructions) {
        return new Question("noul", instructions, null);
    }

    public static Question score(String instructions, List<String> scaleFromLowest) {
        return new Question("score", instructions, scaleFromLowest);
    }

}
