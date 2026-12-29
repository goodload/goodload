// SPDX-License-Identifier: GPL-3.0-or-later
package org.goodload.goodload.execution;

import org.goodload.goodload.core.exceptions.ExecutionFailedException;
import org.goodload.goodload.dsl.Action;
import org.goodload.goodload.dsl.Simulation;
import org.goodload.goodload.plugin.datasink.sqlite.SQLiteSink;
import org.goodload.goodload.plugin.datasink.sqlite.data.SimulationRepository;
import org.goodload.goodload.plugin.datasink.sqlite.models.ActionReportEntity;
import org.goodload.goodload.plugin.datasink.sqlite.models.SimulationEntity;
import org.goodload.goodload.reporting.data.ActionReport;
import org.goodload.goodload.reporting.data.SimulationTree;
import org.goodload.goodload.userconfig.GoodloadUserConfigurationProperties;
import org.goodload.goodload.userconfig.SimulationConfiguration;
import org.goodload.goodload.userconfig.UserArgs;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;
import org.sqlite.SQLiteOpenMode;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.SubmissionPublisher;

import static org.goodload.goodload.dsl.DSL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ActionFailureTests {

    static class Example implements Simulation {
        @Override
        public List<Action> init() {
            return List.of(scenario("load",
                    group("successful", check(session -> true)),
                    group("failed", check("unavailable", session -> false),
                            exec("transfer", session -> {
                                throw new ExecutionFailedException(new IOException("private data")) {
                                    @Override
                                    public String getReportMessage() {
                                        return "FTP timeout";
                                    }
                                };
                            })),
                    exec("network", session -> {
                        throw new ExecutionFailedException(new IOException("private data"));
                    }),
                    exec("custom", session -> {
                        throw new IllegalArgumentException("private data");
                    })));
        }
    }

    private List<ActionReport> runOnce(SimulationTree tree) {
        var reports = new ArrayList<ActionReport>();
        var config = new SimulationConfiguration();
        config.setName("example");
        config.setIterations(1);
        var args = new UserArgs();
        args.setYamlConfiguration(new GoodloadUserConfigurationProperties());

        try (var publisher = new SubmissionPublisher<ActionReport>(Runnable::run, 16)) {
            publisher.consume(reports::add);
            new SimulationRunner(1, 0, config, Example.class, publisher, 10000, args, tree).call();
        }
        return reports;
    }

    @Test
    void nestedFailuresKeepTheirOwnReasonAndPropagateTheFirstToParents() {
        var tree = Simulator.prepareSimulationMetadata(new Example());
        var reports = runOnce(tree);
        assertEquals(8, reports.size());
        assertTrue(reports.get(0).isEndedNormally());
        assertNull(reports.get(0).getErrorMessage());
        assertTrue(reports.get(1).isEndedNormally());
        assertNull(reports.get(1).getErrorMessage());
        assertEquals("Check failed", reports.get(2).getErrorMessage());
        assertEquals("FTP timeout", reports.get(3).getErrorMessage());
        assertEquals("Check failed", reports.get(4).getErrorMessage());
        assertEquals("IOException", reports.get(5).getErrorMessage());
        assertEquals("IllegalArgumentException", reports.get(6).getErrorMessage());
        assertEquals("Check failed", reports.get(7).getErrorMessage());
        assertTrue(reports.subList(2, 8).stream().noneMatch(ActionReport::isEndedNormally));
        assertEquals(tree.getSteps().get(0).getStepId(), reports.get(7).getStepId());
        assertEquals(reports.stream().map(ActionReport::getStepId).toList(),
                runOnce(tree).stream().map(ActionReport::getStepId).toList());
    }

    @Test
    void differentRuntimeStepsAreNotAttributedToAnUnrelatedRegisteredStep() {
        var tree = Simulator.prepareSimulationMetadata(new Example());
        var scenario = tree.getSteps().get(0);
        var original = scenario.getSubSteps().get(0);
        original.setStepName("different");
        scenario.getSubSteps().remove(3);

        var reports = runOnce(tree);
        assertEquals(8, reports.size());
        assertNotEquals(original.getStepId(), reports.get(1).getStepId());
        assertEquals("IllegalArgumentException", reports.get(6).getErrorMessage());
    }

    @Test
    void handlesMissingOrBlankFailureLabels() {
        var report = new ActionReport("step");
        report.fail(" ");
        assertFalse(report.isEndedNormally());
        assertEquals("Execution failed", report.getErrorMessage());
        assertEquals("ExecutionFailedException", new ExecutionFailedException().getReportMessage());
    }

    @Test
    void unnamedChecksHaveAReportLabelAndKeepTheirRegisteredIds() {
        var repository = mock(SimulationRepository.class);
        var sink = new SQLiteSink(null, repository, null);
        var tree = Simulator.prepareSimulationMetadata(new Example());
        var step = tree.getSteps().get(0).getSubSteps().get(0).getSubSteps().get(0);

        sink.registerSimulationSkeletonData(tree);

        var saved = ArgumentCaptor.forClass(SimulationEntity.class);
        verify(repository).saveAndFlush(saved.capture());
        var check = saved.getValue().getSteps().get(0).getSubSteps().get(0).getSubSteps().get(0);
        assertEquals("(unnamed)", check.getStepName());
        assertEquals(step.getStepId(), check.getStepId());
        assertNull(step.getStepName());
    }

    @Test
    void sqliteGroupsFailuresByStepAndMessageUsingAllAttemptsAsDenominator() throws SQLException {
        var sqlite = new SQLiteConfig();
        sqlite.setOpenMode(SQLiteOpenMode.OPEN_MEMORY);
        try (var connection = new SQLiteDataSource(sqlite).getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("schema.sql"));
            checkSummary(new SingleConnectionDataSource(connection, true));
        }
    }

    private void checkSummary(SingleConnectionDataSource database) {
        var config = new Configuration()
                .addAnnotatedClass(ActionReportEntity.class)
                .setPhysicalNamingStrategy(new CamelCaseToUnderscoresNamingStrategy())
                .setProperty("hibernate.dialect", "org.hibernate.community.dialect.SQLiteDialect");
        config.getProperties().put(AvailableSettings.DATASOURCE, database);
        try (var factory = config.buildSessionFactory(); var session = factory.openSession()) {
            var transaction = session.beginTransaction();
            var success = ActionReportEntity.fromAction(new ActionReport("one"));
            session.persist(success);
            for (var reason : List.of("timeout", "timeout", "unavailable")) {
                var failed = new ActionReport("one");
                failed.fail(reason);
                session.persist(ActionReportEntity.fromAction(failed));
            }
            var other = new ActionReport("two");
            other.fail("timeout");
            session.persist(ActionReportEntity.fromAction(other));
            transaction.commit();
            session.clear();

            assertNull(session.find(ActionReportEntity.class, success.getId()).getErrorMessage());
            session.doWork(connection -> {
                try (var statement = connection.createStatement();
                     var rows = statement.executeQuery("select * from action_error_summary order by step_id, error_message")) {
                    assertTrue(rows.next());
                    assertEquals("timeout", rows.getString("error_message"));
                    assertEquals(2, rows.getInt("failure_count"));
                    assertEquals(50.0, rows.getDouble("failure_percentage"));
                    assertTrue(rows.next());
                    assertEquals("unavailable", rows.getString("error_message"));
                    assertEquals(25.0, rows.getDouble("failure_percentage"));
                    assertTrue(rows.next());
                    assertEquals("two", rows.getString("step_id"));
                    assertEquals(100.0, rows.getDouble("failure_percentage"));
                    assertFalse(rows.next());
                }
            });
        }
    }
}
