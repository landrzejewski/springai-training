package pl.training.springai.agent.chain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Function;

/**
 * Small typed pipeline: the output of one step is the input of the next, and the compiler checks that the types match.
 */
public final class Chain<I, O> {

    private static final Logger LOGGER = LoggerFactory.getLogger(Chain.class);

    private final Function<I, O> pipeline;

    private Chain(Function<I, O> pipeline) {
        this.pipeline = pipeline;
    }

    public static <I> Chain<I, I> start() {
        return new Chain<>(Function.identity());
    }

    public <R> Chain<I, R> then(String name, Function<? super O, ? extends R> step) {
        return new Chain<>(input -> run(name, step, pipeline.apply(input)));
    }

    public O execute(I input) {
        return pipeline.apply(input);
    }

    private static <T, R> R run(String name, Function<? super T, ? extends R> step, T input) {
        var start = System.nanoTime();
        var result = step.apply(input);
        LOGGER.info("[CHAIN] {} completed in {} ms", name, (System.nanoTime() - start) / 1_000_000);
        return result;
    }

}
