package pl.training.springai.agent;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.training.springai.agent.chain.CodeReview;
import pl.training.springai.agent.chain.CodeReviewChain;
import pl.training.springai.agent.evaluator.CodeOptimizer;
import pl.training.springai.agent.evaluator.OptimizedCode;
import pl.training.springai.agent.orchestrator.ProjectOrchestrator;
import pl.training.springai.agent.orchestrator.ProjectResult;
import pl.training.springai.agent.parallel.CodeAnalysisReport;
import pl.training.springai.agent.parallel.CodeAnalysisRequest;
import pl.training.springai.agent.parallel.ParallelCodeAnalyzer;
import pl.training.springai.agent.router.RoutedTicket;
import pl.training.springai.agent.router.TicketRouter;
import pl.training.springai.model.PromptRequest;

/**
 * Basic agentic workflows: chaining, routing, parallelization, orchestrator with workers and evaluator with optimizer.
 * The control flow is written in Java and the model performs the individual steps.
 */
@RestController
@RequestMapping("agents")
public class AgentController {

    private final CodeReviewChain codeReviewChain;
    private final TicketRouter ticketRouter;
    private final ParallelCodeAnalyzer codeAnalyzer;
    private final ProjectOrchestrator projectOrchestrator;
    private final CodeOptimizer codeOptimizer;

    public AgentController(CodeReviewChain codeReviewChain, TicketRouter ticketRouter, ParallelCodeAnalyzer codeAnalyzer,
                           ProjectOrchestrator projectOrchestrator, CodeOptimizer codeOptimizer) {
        this.codeReviewChain = codeReviewChain;
        this.ticketRouter = ticketRouter;
        this.codeAnalyzer = codeAnalyzer;
        this.projectOrchestrator = projectOrchestrator;
        this.codeOptimizer = codeOptimizer;
    }

    @PostMapping("chain")
    public CodeReview chain(@RequestBody PromptRequest promptRequest) {
        return codeReviewChain.review(promptRequest.userPromptText());
    }

    @PostMapping("route")
    public RoutedTicket route(@RequestBody PromptRequest promptRequest) {
        return ticketRouter.route(promptRequest.userPromptText());
    }

    @PostMapping("parallel")
    public CodeAnalysisReport parallel(@RequestBody CodeAnalysisRequest request) {
        return codeAnalyzer.analyze(request);
    }

    @PostMapping("orchestrate")
    public ProjectResult orchestrate(@RequestBody PromptRequest promptRequest) {
        return projectOrchestrator.execute(promptRequest.userPromptText());
    }

    @PostMapping("optimize")
    public OptimizedCode optimize(@RequestBody PromptRequest promptRequest) {
        return codeOptimizer.optimize(promptRequest.userPromptText());
    }

}
