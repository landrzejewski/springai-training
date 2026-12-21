package pl.training.springai.tools;

import java.util.function.Function;
import java.util.logging.Logger;

public class Power implements Function<DoubleValue, Double> {

    private final Logger logger = Logger.getLogger(Power.class.getName());

    @Override
    public Double apply(DoubleValue value) {
        logger.info("Tool: Power");
        return value.value() * value.value();
    }

}
