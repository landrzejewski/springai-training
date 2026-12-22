package pl.training.springai.tools;

import org.springframework.ai.tool.toolsearch.ToolIndex;
import org.springframework.ai.tool.toolsearch.ToolReference;
import org.springframework.ai.tool.toolsearch.ToolSearchRequest;
import org.springframework.ai.tool.toolsearch.ToolSearchResponse;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Decorator that remembers the searches, so the endpoint can show which tools the model looked for.
 */
public class RecordingToolIndex implements ToolIndex {

    private final ToolIndex delegate;
    private final List<ToolSearchResponse> searches = new CopyOnWriteArrayList<>();

    public RecordingToolIndex(ToolIndex delegate) {
        this.delegate = delegate;
    }

    @Override
    public void indexTool(String sessionId, ToolReference toolReference) {
        delegate.indexTool(sessionId, toolReference);
    }

    @Override
    public void indexTools(String sessionId, List<ToolReference> toolReferences) {
        delegate.indexTools(sessionId, toolReferences);
    }

    @Override
    public ToolSearchResponse search(ToolSearchRequest toolSearchRequest) {
        var response = delegate.search(toolSearchRequest);
        searches.add(response);
        return response;
    }

    @Override
    public void clearIndex(String sessionId) {
        delegate.clearIndex(sessionId);
    }

    public List<ToolSearchResponse> searches() {
        return List.copyOf(searches);
    }

}
