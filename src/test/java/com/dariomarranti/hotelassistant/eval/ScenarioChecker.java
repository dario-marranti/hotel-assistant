package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.SearchParams;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Compara lo que pasó con lo que el escenario esperaba. Devuelve una descripción por cada diferencia. */
final class ScenarioChecker {

    private static final String BACKEND_RESULT_PREFIX = "Resultado generado por el backend";

    private ScenarioChecker() {
    }

    static List<String> check(Scenario scenario, ScenarioRunner.Outcome outcome) {
        List<String> failures = new ArrayList<>();
        if (outcome.error() != null) {
            failures.add(String.format("el sistema lanzó %s: %s",
                    outcome.error().getClass().getSimpleName(), outcome.error().getMessage()));
            return failures;
        }

        Scenario.Expect expect = scenario.expect();
        String reply = outcome.result().reply();

        if (expect.replyEquals() != null && !expect.replyEquals().equals(reply)) {
            failures.add(String.format("reply: esperado '%s' real '%s'", expect.replyEquals(), reply));
        }
        if (expect.replyContains() != null) {
            for (String fragment : expect.replyContains()) {
                if (reply == null || !reply.contains(fragment)) {
                    failures.add(String.format("reply no contiene '%s' (real: '%s')", fragment, reply));
                }
            }
        }
        if (expect.toolsUsed() != null && !expect.toolsUsed().equals(outcome.result().toolsUsed())) {
            failures.add(String.format("toolsUsed: esperado %s real %s",
                    expect.toolsUsed(), outcome.result().toolsUsed()));
        }
        if (expect.llmCalls() != null && expect.llmCalls() != outcome.llmCalls().size()) {
            failures.add(String.format("llmCalls: esperado %d real %d", expect.llmCalls(), outcome.llmCalls().size()));
        }
        if (expect.registerCalls() != null) {
            checkRegisterCalls(expect.registerCalls(), outcome.registerCalls(), failures);
        }
        if (expect.countCalls() != null && !expect.countCalls().equals(outcome.countCalls())) {
            failures.add(String.format("countCalls: esperado %s real %s", expect.countCalls(), outcome.countCalls()));
        }
        if (expect.catalogCalls() != null) {
            checkCatalogCalls(expect.catalogCalls(), outcome.catalogCalls(), failures);
        }

        String seenByModel = textSeenByModel(outcome);
        if (expect.modelSaw() != null) {
            for (String fragment : expect.modelSaw()) {
                if (!seenByModel.contains(fragment)) {
                    failures.add(String.format("el modelo no recibió '%s'", fragment));
                }
            }
        }
        if (expect.modelDidNotSee() != null) {
            for (String fragment : expect.modelDidNotSee()) {
                if (seenByModel.contains(fragment)) {
                    failures.add(String.format("el modelo recibió '%s' y no debía", fragment));
                }
            }
        }
        if (expect.toolsOfferedOnFirstCall() != null && !outcome.llmCalls().isEmpty()) {
            int actual = outcome.llmCalls().get(0).tools().size();
            if (actual != expect.toolsOfferedOnFirstCall()) {
                failures.add(String.format("herramientas ofrecidas en la 1.ª llamada: esperado %d real %d",
                        expect.toolsOfferedOnFirstCall(), actual));
            }
        }
        if (expect.toolsOfferedOnLastCall() != null && !outcome.llmCalls().isEmpty()) {
            int actual = outcome.llmCalls().get(outcome.llmCalls().size() - 1).tools().size();
            if (actual != expect.toolsOfferedOnLastCall()) {
                failures.add(String.format("herramientas ofrecidas en la última llamada: esperado %d real %d",
                        expect.toolsOfferedOnLastCall(), actual));
            }
        }
        if (expect.onlyInRole() != null) {
            checkOnlyInRole(expect.onlyInRole(), outcome, failures);
        }
        return failures;
    }

    private static void checkRegisterCalls(List<Scenario.ExpectedRegister> expected, List<SearchParams> actual,
                                           List<String> failures) {
        if (expected.size() != actual.size()) {
            failures.add(String.format("registerSearch se llamó %d veces, esperado %d", actual.size(), expected.size()));
            return;
        }
        for (int i = 0; i < expected.size(); i++) {
            Scenario.ExpectedRegister e = expected.get(i);
            SearchParams a = actual.get(i);
            boolean same = e.hotelId().equals(a.hotelId())
                    && e.checkIn().equals(a.checkIn().toString())
                    && e.checkOut().equals(a.checkOut().toString())
                    && e.ages().equals(a.ages());
            if (!same) {
                failures.add(String.format("registerSearch #%d: esperado %s real %s", i + 1, e, a));
            }
        }
    }

    private static void checkCatalogCalls(List<Scenario.ExpectedCatalogCall> expected,
                                          List<ScenarioCatalog.Call> actual, List<String> failures) {
        if (expected.size() != actual.size()) {
            failures.add(String.format("el catálogo se consultó %d veces, esperado %d", actual.size(), expected.size()));
            return;
        }
        for (int i = 0; i < expected.size(); i++) {
            Scenario.ExpectedCatalogCall e = expected.get(i);
            ScenarioCatalog.Call a = actual.get(i);
            boolean same = Objects.equals(e.query(), a.query())
                    && Objects.equals(e.hotelId(), a.hotelId())
                    && e.topK() == a.topK()
                    && Double.compare(e.minScore(), a.minScore()) == 0;
            if (!same) {
                failures.add(String.format("catálogo #%d: esperado %s real %s", i + 1, e, a));
            }
        }
    }

    private static void checkOnlyInRole(Scenario.RoleExpectation expectation, ScenarioRunner.Outcome outcome,
                                        List<String> failures) {
        boolean seenAtAll = false;
        for (ScriptedLlmClient.Call call : outcome.llmCalls()) {
            for (ChatMessage message : call.messages()) {
                if (message.content() != null && message.content().contains(expectation.text())) {
                    seenAtAll = true;
                    if (!message.role().name().equals(expectation.role())) {
                        failures.add(String.format("'%s' apareció en un mensaje %s y solo debía estar en %s",
                                expectation.text(), message.role(), expectation.role()));
                    }
                }
            }
        }
        if (!seenAtAll) {
            failures.add(String.format("'%s' nunca llegó al modelo (la prueba no verifica nada)", expectation.text()));
        }
    }

    /** Todo lo que el modelo recibió como resultado de herramientas o del backend (no el mensaje original). */
    static String textSeenByModel(ScenarioRunner.Outcome outcome) {
        StringBuilder seen = new StringBuilder();
        for (ScriptedLlmClient.Call call : outcome.llmCalls()) {
            for (ChatMessage message : call.messages()) {
                boolean toolOutput = message.role() == ChatMessage.Role.TOOL;
                boolean backendResult = message.role() == ChatMessage.Role.USER
                        && message.content() != null && message.content().startsWith(BACKEND_RESULT_PREFIX);
                if (toolOutput || backendResult) {
                    seen.append(message.content()).append('\n');
                }
            }
        }
        return seen.toString();
    }
}
