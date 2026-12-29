/*
 * Copyright (C) 2021 Divyansh Shekhar Gaur
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.goodload.goodload.execution;

import lombok.extern.slf4j.Slf4j;
import org.goodload.goodload.core.exceptions.ExecutionFailedException;
import org.goodload.goodload.dsl.*;
import org.goodload.goodload.exceptions.CheckFailedException;
import org.goodload.goodload.internal.Util;
import org.goodload.goodload.reporting.data.ActionReport;
import org.goodload.goodload.reporting.data.SimulationTree;
import org.goodload.goodload.reporting.data.StepSkeletonData;
import org.goodload.goodload.userconfig.SimulationConfiguration;
import org.goodload.goodload.userconfig.UserArgs;

import java.util.Iterator;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.SubmissionPublisher;

/**
 * Runs a simulation in a thread.
 * n instances of SimulationRunner should be run for n concurrency.
 *
 * @author Divyansh Shekhar Gaur <divyanshshekhar@users.noreply.github.com>
 * @since 1.0
 */
@Slf4j
class SimulationRunner implements Callable<Void> {

    /**
     * After how many milliseconds the runner should start execution.
     */
    private final long runAfterMillis;

    /**
     * The configuration of the simulation that this runner will execute.
     */
    private final SimulationConfiguration simulationConfig;

    /**
     * The class file containing the simulation that this runner will execute.
     */
    private final Class<? extends Simulation> simulationClass;

    private final SubmissionPublisher<ActionReport> actionReportSubmissionPublisher;

    /**
     * Tag to identify the runner in the logs. It has the format "Simulation `%s` : Runner %d:"
     * and contains the simulation name and an integer as ID of the runner.
     */
    private final String tag;

    /**
     * The ID of the current runner.
     */
    private final String runnerId;

    private final SimulationTree simulationMetadata;

    /**
     * For how many milliseconds should the simulation execute.
     * New iterations will be started until the duration is over.
     * This is not being read directly from simulation config as
     * the {@link Simulator} might want to override the value if
     * the value exceeds the maxHoldFor value.
     */
    private final long holdForMillis;

    /**
     * The options set by the user either from command line or parsed from the config file.
     */
    private final UserArgs userArgs;

    /**
     * Creates a runner to execute a simulation asynchronously.
     * One runner maintains one concurrency.
     *
     * @param runnerId         The unique ID by which to identify the runner.
     * @param runAfterMillis   After how many milliseconds should the runner start execution.
     * @param simulationConfig The configuration of the simulation that the runner will execute.
     * @param simulationClass  The class file of the simulation that the runner will execute.
     * @param holdForMillis    For how many milliseconds should the simulation execute.
     *                         This is not being read directly from simulation config as
     *                         the {@link Simulator} might want to override the value if
     *                         the value exceeds the maxHoldFor value.
     * @param userArgs         The options set by the user either from command line or parsed from the config file.
     * @param simulationMetadata Shared IDs for the steps registered with the report sink.
     */
    SimulationRunner(
            int runnerId,
            int runAfterMillis,
            SimulationConfiguration simulationConfig,
            Class<? extends Simulation> simulationClass,
            SubmissionPublisher<ActionReport> actionReportSubmissionPublisher,
            long holdForMillis,
            UserArgs userArgs,
            SimulationTree simulationMetadata) {
        this.simulationMetadata = simulationMetadata;
        this.runAfterMillis = runAfterMillis;
        this.simulationConfig = simulationConfig;
        this.simulationClass = simulationClass;
        this.actionReportSubmissionPublisher = actionReportSubmissionPublisher;
        this.runnerId = String.valueOf(runnerId);
        this.holdForMillis = holdForMillis;
        this.userArgs = userArgs;

        tag = String.format("Simulation `%s` : Runner %d:", simulationConfig.getName(), runnerId);
    }

    @Override
    public Void call() {
        log.debug("{} : Started", tag);

        try {
            Thread.sleep(runAfterMillis);

            long startTimestamp = Util.currentTimestamp();
            // Time after which no iterations will be started
            long endIterationsWhenTimestamp = startTimestamp + holdForMillis;

            var simulation = simulationClass.getDeclaredConstructor().newInstance();

            simulation.beforeSimulation();

            var scenarios = simulation.init();
            var scenarioSteps = simulationMetadata.getSteps().iterator();

            // Sequentially execute all scenarios in the given simulation
            for (var currentScenario : scenarios) {
                var scenarioStep = matchingStep(currentScenario, scenarioSteps);

                simulation.beforeEachScenario(currentScenario.getName());

                // Run iterations until the hold-for duration is over, or user-defined number of iterations
                // have been completed.
                for (var iterationIndex = 0;
                     Util.currentTimestamp() <= endIterationsWhenTimestamp
                             && (simulationConfig.getIterations() == null || iterationIndex < simulationConfig.getIterations());
                     iterationIndex++
                ) {
                    maintainThroughput(startTimestamp, iterationIndex);

                    simulation.beforeEachIteration(currentScenario.getName(), iterationIndex);

                    var session = new Session();
                    session.setCustomConfigurationProperties(userArgs.getYamlConfiguration().getCustom());

                    execute(session, currentScenario, scenarioStep, iterationIndex);

                    simulation.afterEachIteration(currentScenario.getName(), iterationIndex);

                    log.trace("{}: Iteration {} finished", tag, iterationIndex);
                }

                simulation.afterEachScenario(currentScenario.getName());
            }

            simulation.afterSimulation();

        } catch (InterruptedException e) {
            log.error(String.format("%s : The runner thread was interrupted.", tag), e);
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error(String.format("%s : Unknown exception occurred during execution: ", tag), e);
        }

        log.debug("{} : Ended", tag);
        return null;
    }

    // Each runner creates new actions with random IDs. Match the registered
    // tree by position and name. A different runtime step must not be counted
    // against an unrelated step in the original simulation.
    private static StepSkeletonData matchingStep(Action action, Iterator<StepSkeletonData> steps) {
        if (steps.hasNext()) {
            var step = steps.next();
            if (Objects.equals(step.getStepName(), action.getName())) {
                return step;
            }
        }
        return Simulator.mapActionToStepSkeletonData(action);
    }

    /**
     * Execute all the steps in the given action recursively and generate report.
     *
     * @param session        The session object holding information about current iteration.
     * @param action         The action whose steps are to be executed.
     * @param metadata       The registered step, shared across runner instances.
     * @param iterationIndex The iteration in which this action is getting executed.
     * @return the completed report, including the first failure of any nested step.
     */
    private ActionReport execute(Session session, Action action, StepSkeletonData metadata, int iterationIndex) {
        var actionReport = new ActionReport(metadata.getStepId());
        actionReport.setStepName(action.getName());
        actionReport.setIterationIndex(iterationIndex);
        actionReport.setRunnerId(runnerId);
        actionReport.setStartTimestampInMillis(Util.currentTimestamp());

        var children = metadata.getSubSteps().iterator();
        for (var step : action.getExecutionSequence()) {
            if (step instanceof Action nestedAction) {
                var child = execute(session, nestedAction, matchingStep(nestedAction, children), iterationIndex);
                if (!child.isEndedNormally()) {
                    actionReport.fail(child.getErrorMessage());
                }
                continue;
            }
            try {
                if (step instanceof Check check) {
                    if (!check.condition(session)) {
                        throw new CheckFailedException(simulationConfig.getName(), action);
                    }
                } else if (step instanceof Executable executable) {
                    executable.function(session);
                }
            } catch (Exception e) {
                actionReport.fail(reportMessage(e));
            }
        }
        actionReport.setEndTimestampInMillis(Util.currentTimestamp());

        actionReportSubmissionPublisher.submit(actionReport);
        log.trace("{}: Submitted action report {}", tag, actionReport);

        return actionReport;
    }

    private static String reportMessage(Exception failure) {
        if (failure instanceof CheckFailedException) {
            return "Check failed";
        }
        if (failure instanceof ExecutionFailedException executionFailure) {
            return executionFailure.getReportMessage();
        }
        // Exception text can contain request data, credentials or unique IDs.
        return failure.getClass().getSimpleName();
    }

    /**
     * Sleep the thread for some time to maintain max throughput.
     * Throughput is the number simulation iterations per second.
     * The sleep time needed is calculated using formula- <br/>
     * sleep time (Tsl) = iterationCount (C) / max throughput (M) - simulation duration (T)
     *
     * @param startTimestamp When the simulation was started.
     * @param iterationCount How many iterations have been completed till now.
     * @throws InterruptedException If the sleeping thread is interrupted.
     */
    private void maintainThroughput(long startTimestamp, int iterationCount)
            throws InterruptedException {
        var maxThroughput = simulationConfig.getThroughput();

        if (maxThroughput == null) {
            return;
        }
        long simulationDurationInSeconds = (Util.currentTimestamp() - startTimestamp) / 1000;
        float currentThroughput = (float) iterationCount /
                simulationDurationInSeconds;
        if (currentThroughput > maxThroughput) {
            long requiredWaitTimeInSeconds = iterationCount / maxThroughput - simulationDurationInSeconds;
            if (requiredWaitTimeInSeconds * 1000 > 0) {
                Thread.sleep(requiredWaitTimeInSeconds * 1000);
            }
        }
    }
}