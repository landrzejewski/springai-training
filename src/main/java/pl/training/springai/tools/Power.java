package pl.training.springai.tools;

import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Tool written as a plain {@code Function}; its name and description are given during registration.
 */
public class Power implements Function<DoubleValue, Double> {

    private final Logger logger = Logger.getLogger(Power.class.getName());

    @Override
    public Double apply(DoubleValue value) {
        logger.info("Tool: Power");
        return value.value() * value.value();
    }

}
