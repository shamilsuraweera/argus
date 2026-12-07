package lk.argus.api.copilot;

import java.util.List;

/** Creates model sessions. The Claude implementation is the only one wired in; tests supply a fake. */
public interface ModelGateway {

    ModelSession open(String systemPrompt, List<ModelSession.ToolSpec> tools);

    String modelName();
}
