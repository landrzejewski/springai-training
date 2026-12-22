package pl.training.springai.exercises.evaluation;

import org.springframework.web.bind.annotation.*;
import pl.training.springai.exercises.support.SupportOptions;

@RestController
@RequestMapping("kb/eval")
public class RagEvaluationController {

    private final RagEvaluationService evaluationService;

    public RagEvaluationController(RagEvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    @PostMapping("retrieval")
    public RetrievalEvaluationReport retrieval(@RequestParam(defaultValue = "5") int topK,
                                               @RequestParam(defaultValue = "0.3") double threshold) {
        return evaluationService.evaluateRetrieval(topK, threshold);
    }

    @PostMapping("answers")
    public AnswerEvaluationReport answers(@RequestParam(defaultValue = "5") int topK,
                                          @RequestParam(defaultValue = "0.3") double threshold,
                                          @RequestParam(required = false) Integer maxPerSource) {
        return evaluationService.evaluateAnswers(new SupportOptions(topK, threshold, null, false, false, maxPerSource));
    }

}
