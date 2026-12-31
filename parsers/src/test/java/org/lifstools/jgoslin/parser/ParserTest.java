/*
 * Copyright 2021 Dominik Kopczynski, Nils Hoffmann.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.lifstools.jgoslin.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.lifstools.jgoslin.domain.ConstraintViolationException;
import org.lifstools.jgoslin.domain.KnownFunctionalGroups;
import org.lifstools.jgoslin.domain.LipidAdduct;
import org.lifstools.jgoslin.domain.StringFunctions;

/**
 * Tests for the parts of {@link Parser} that all grammars have in common.
 */
public class ParserTest {

    private static final String AB_GRAMMAR = "grammar AB;\nab: a b | ab b;\na: 'a';\nb: 'b';\n";

    private static class TextParser extends Parser<String> {

        TextParser(String grammar) {
            super(grammar, '\'');
        }

        @Override
        public BaseParserEventHandler<String> newEventHandler() {
            return new TextHandler("ab_pre_event");
        }
    }

    /**
     * Collects the text of all nodes of the given event.
     */
    private static class TextHandler extends BaseParserEventHandler<String> {

        TextHandler(String event) {
            registeredEvents.put(event, node -> content = (content == null ? "" : content + ",") + node.getText());
        }

        @Override
        protected void resetParser(TreeNode node) {
        }
    }

    @Test
    public void testDefaultGrammarIsReadOnce() {
        assertSame(new SwissLipidsParser().NTtoNT, new SwissLipidsParser().NTtoNT);
        assertSame(new SumFormulaParser().rightPair, new SumFormulaParser().rightPair);
        assertNotSame(new SwissLipidsParser().NTtoNT, new LipidMapsParser().NTtoNT);
        assertEquals("SwissLipids", new SwissLipidsParser().grammarName);
    }

    @Test
    public void testCustomGrammarIsNotShared() {
        String grammar = StringFunctions.getResourceAsString("SwissLipids.g4");
        SwissLipidsParser custom = new SwissLipidsParser(new KnownFunctionalGroups(), grammar, '\'');
        assertNotSame(new SwissLipidsParser().NTtoNT, custom.NTtoNT);
        assertEquals("PC 16:0/18:1(9Z)", custom.parse("PC(16:0/18:1(9Z))", custom.newEventHandler()).getLipidString());
    }

    @Test
    public void testEventsInTextOrder() {
        TextParser parser = new TextParser(AB_GRAMMAR);
        assertEquals("abbb,abb,ab", parser.parse("abbb", new TextHandler("ab_pre_event")));
        assertEquals("ab,abb,abbb", parser.parse("abbb", new TextHandler("ab_post_event")));
    }

    @Test
    public void testRulePairsFireNoEvents() {
        // the pair 'a b' is reached through a chain of single rules
        TextParser parser = new TextParser("grammar AB;\nstart: c EOF;\nc: d;\nd: a b;\na: 'a';\nb: 'b';\n");
        for (String event : List.of("a_pre_event", "a_post_event")) {
            assertEquals("a", parser.parse("ab", new TextHandler(event)));
        }
        for (String event : List.of("b_pre_event", "b_post_event")) {
            assertEquals("b", parser.parse("ab", new TextHandler(event)));
        }
        assertEquals("ab", parser.parse("ab", new TextHandler("d_pre_event")));
    }

    @Test
    public void testLongText() {
        TextParser parser = new TextParser("grammar AB;\nstart: ab EOF;\nab: a b | ab b;\na: 'a';\nb: 'b';\n");
        String text = "a" + "b".repeat(200);
        assertTrue(parser.parse(text, parser.newEventHandler()).startsWith(text + ","));
        BaseParserEventHandler<String> handler = parser.newEventHandler();
        assertNull(parser.parse(text + "a", handler, false));
        assertEquals(text, handler.getErrorMessage());
    }

    @Test
    public void testTextOutsideOfTheGrammar() {
        TextParser parser = new TextParser(AB_GRAMMAR);
        for (String text : List.of("", "a", "x", "abx")) {
            BaseParserEventHandler<String> handler = parser.newEventHandler();
            assertNull(parser.parse(text, handler, false));
            assertEquals("", handler.getErrorMessage());
        }
    }

    @Test
    public void testParserWithoutGrammar() {
        Parser<String> parser = new Parser<String>() {
            @Override
            public BaseParserEventHandler<String> newEventHandler() {
                return new BaseParserEventHandler<String>() {
                    @Override
                    protected void resetParser(TreeNode node) {
                    }
                };
            }
        };
        assertNull(parser.parse("ab", parser.newEventHandler(), false));
    }

    @Test
    public void testUnknownEventsAreAlwaysRejected() {
        TextParser parser = new TextParser(AB_GRAMMAR);
        assertEquals("ab", parser.parse("ab", new TextHandler("ab_pre_event")));
        // another handler of the same type, but with an event that the grammar does not have
        ConstraintViolationException unknownRule = assertThrows(ConstraintViolationException.class,
                () -> parser.parse("ab", new TextHandler("c_pre_event")));
        assertEquals("Parser event handler error: rule 'c' in event 'c_pre_event' is not present in the grammar 'AB'", unknownRule.getMessage());
        assertThrows(ConstraintViolationException.class, () -> parser.parse("ab", new TextHandler("ab")));
    }

    @Test
    public void testHandlerIsUsedWithSeveralGrammars() {
        TextHandler handler = new TextHandler("ab_pre_event");
        assertEquals("ab", new TextParser(AB_GRAMMAR).parse("ab", handler));
        assertEquals("cd", new TextParser("grammar CD;\nab: c d;\nc: 'c';\nd: 'd';\n").parse("cd", handler));
    }

    @Test
    public void testParserIsSharedByThreads() throws Exception {
        SwissLipidsParser parser = new SwissLipidsParser();
        List<String> expected = new ArrayList<>();
        List<Future<String>> results = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (int i = 0; i < 400; ++i) {
                String chains = (14 + i % 8) + ":0/" + (16 + i % 5) + ":1(9Z)";
                expected.add("PC " + chains);
                results.add(pool.submit(() -> {
                    LipidAdduct lipid = parser.parse("PC(" + chains + ")", parser.newEventHandler());
                    return lipid.getLipidString();
                }));
            }
            List<String> names = new ArrayList<>();
            for (Future<String> result : results) {
                names.add(result.get(30, TimeUnit.SECONDS));
            }
            assertEquals(expected, names);
        } finally {
            pool.shutdownNow();
        }
    }
}
