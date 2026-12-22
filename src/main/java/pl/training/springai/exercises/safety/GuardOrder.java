package pl.training.springai.exercises.safety;

import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.ai.session.advisor.SessionTurnAdvisor;

/**
 * Order of the guards. The cheap pattern check runs before the topic classifier, which calls a model.
 */
public final class GuardOrder {

    // Input guards are outside the session turn: blocked messages are not saved in the history
    public static final int PROMPT_INJECTION = SessionTurnAdvisor.DEFAULT_ORDER - 100;
    public static final int TOPIC_GUARD = SessionTurnAdvisor.DEFAULT_ORDER - 50;
    // Inside the memory advisor, so the history stores the masked answer and not the original one
    public static final int OUTPUT_POLICY = SessionMemoryAdvisor.DEFAULT_ORDER + 100;

    private GuardOrder() {
    }

}
