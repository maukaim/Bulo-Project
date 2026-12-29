package com.maukaim.bulo.runs.orchestrators.core.utils;

import com.maukaim.bulo.commons.models.ContextStageId;
import com.maukaim.bulo.runs.orchestrators.data.OrchestrableRunContext;
import com.maukaim.bulo.runs.orchestrators.data.definition.OutputProvider;
import com.maukaim.bulo.runs.orchestrators.data.runs.flow.ContextualizedStageDependency;
import com.maukaim.bulo.runs.orchestrators.data.runs.flow.ContextStageAncestor;
import com.maukaim.bulo.runs.orchestrators.data.runs.stage.*;

import java.util.*;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.toMap;

public class OrchestrableUtils {

    public Set<RunDependency> getRunDependencies(ContextStageId contextStageId,
                                                        OrchestrableRunContext<?> orchestrableRunContext,
                                                        Set<StageRun<?>> previousRuns) {
        Set<RunDependency> result = new HashSet<>();

        Set<ContextualizedStageDependency> contextStageDependencies = orchestrableRunContext.getExecutionGraph().getFlowStageDependencies(contextStageId);
        for (ContextualizedStageDependency contextualizedStageDependency : contextStageDependencies) {
            String inputId = contextualizedStageDependency.getInputId();
            Set<ContextStageAncestor> flowStageAncestors = contextualizedStageDependency.getAncestors();
            Set<StageRunAncestor> stageRunAncestors = getStageRunAncestors(flowStageAncestors, previousRuns);
            result.add(new RunDependency(inputId, stageRunAncestors));
        }

        return result;
    }

    private static Set<StageRunAncestor> getStageRunAncestors(Set<ContextStageAncestor> contextStageAncestors,
                                                              Set<StageRun<?>> previousRuns) {
        if (contextStageAncestors == null || contextStageAncestors.isEmpty()) {
            return Set.of();
        }

        Map<ContextStageId, StageRun<?>> alreadyRanFlowStageIdByStageRunIds = previousRuns.stream()
                .collect(toMap(
                        stageRun -> stageRun.getContextualizedStageId(),
                        stageRun -> stageRun
                ));
        // StageRunAncestor equality only considers the run ID, so combine outputs first.
        Map<String, Set<String>> outputsByRun = new HashMap<>();
        for (ContextStageAncestor ancestor : contextStageAncestors) {
            StageRun<?> run = alreadyRanFlowStageIdByStageRunIds.get(ancestor.getContextStageId());
            collectOutputs(run, ancestor.getOutputIds(), outputsByRun);
        }
        return outputsByRun.entrySet().stream()
                .map(entry -> new StageRunAncestor(entry.getKey(), entry.getValue()))
                .collect(Collectors.toSet());
    }

    private static void collectOutputs(StageRun<?> run, Set<String> expectedOutputs,
                                       Map<String, Set<String>> outputsByRun) {
        if (run instanceof TechnicalStageRun) {
            outputsByRun.computeIfAbsent(run.getStageRunId(), id -> new HashSet<>()).addAll(expectedOutputs);
            return;
        }
        if (!(run instanceof FunctionalStageRun)) {
            throw new RuntimeException("StageRun type not supported: " + run.getClass().getName());
        }

        FunctionalStageRun functionalStageRun = (FunctionalStageRun) run;
        Map<ContextStageId, StageRun<?>> runMap = functionalStageRun.getAllStageRuns().stream()
                .collect(toMap(
                        StageRun::getContextualizedStageId,
                        stageRun -> stageRun
                ));

        for (OutputProvider outputProvider : functionalStageRun.getOutputProviders()) {
            StageRun<?> stageRun = runMap.get(outputProvider.getContextStageId());
            if(stageRun == null){
                throw new RuntimeException("No Run available for contextStageId " + outputProvider.getContextStageId());
            }
            Set<String> providedOutputs = outputProvider.getOutputIds().stream()
                    .filter(expectedOutputs::contains)
                    .collect(Collectors.toSet());
            if (!providedOutputs.isEmpty()) {
                collectOutputs(stageRun, providedOutputs, outputsByRun);
            }
        }
    }
}
