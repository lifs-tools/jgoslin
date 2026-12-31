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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.lifstools.jgoslin.domain.StringFunctions;

/**
 * The content of a grammar, as read by
 * {@link Parser#readGrammar(java.lang.String)}, with additional lookup tables
 * for {@link Parser#parse_regular}. It is not changed after it was read, so
 * that parsers and threads can share it.
 *
 * @author Nils Hoffmann
 */
final class Grammar {

    /**
     * The grammars that are part of jgoslin, by resource name. Grammars
     * provided by users are not kept here.
     */
    private static final Map<String, Grammar> DEFAULT_GRAMMARS = new ConcurrentHashMap<>();

    final long nextFreeRuleIndex;
    final HashMap<Character, HashSet<Long>> TtoNT;
    final HashMap<Character, Long> originalTtoNT;
    final HashMap<String, Long> ruleToNT;
    final HashMap<Long, HashSet<Long>> NTtoNT;
    final HashMap<Long, String> NTtoRule;
    final HashMap<Long, ArrayList<Long>> substitution;
    final ArrayList<Bitfield> rightPair;
    final String grammarName;
    final boolean usedEof;

    /**
     * All rule names and the names of all events that they can fire.
     */
    final Set<String> ruleNames;
    final Set<String> eventNames;

    // event names by rule index, null for rules without a name
    private final String[] preEvents;
    private final String[] postEvents;

    private final Map<Character, int[]> terminalRules;

    // hash table with open addressing, from the key of a rule pair to the rules that produce the pair
    private final long[] pairKeys;
    private final int[][] pairRules;

    Grammar(Parser<?> parser) {
        nextFreeRuleIndex = parser.nextFreeRuleIndex;
        TtoNT = parser.TtoNT;
        originalTtoNT = parser.originalTtoNT;
        ruleToNT = parser.ruleToNT;
        NTtoNT = parser.NTtoNT;
        NTtoRule = parser.NTtoRule;
        substitution = parser.substitution;
        rightPair = parser.rightPair;
        grammarName = parser.grammarName;
        usedEof = parser.usedEof;

        ruleNames = Collections.unmodifiableSet(new HashSet<>(ruleToNT.keySet()));
        eventNames = new HashSet<>();
        for (String ruleName : ruleNames) {
            eventNames.add(ruleName + "_pre_event");
            eventNames.add(ruleName + "_post_event");
        }

        preEvents = new String[(int) nextFreeRuleIndex];
        postEvents = new String[(int) nextFreeRuleIndex];
        for (Entry<Long, String> rule : NTtoRule.entrySet()) {
            preEvents[rule.getKey().intValue()] = rule.getValue() + "_pre_event";
            postEvents[rule.getKey().intValue()] = rule.getValue() + "_post_event";
        }

        terminalRules = new HashMap<>();
        for (Entry<Character, HashSet<Long>> terminal : TtoNT.entrySet()) {
            terminalRules.put(terminal.getKey(), toArray(terminal.getValue()));
        }

        // at most half full
        int size = Integer.highestOneBit(Math.max(NTtoNT.size(), 1)) << 2;
        pairKeys = new long[size];
        pairRules = new int[size][];
        for (Entry<Long, HashSet<Long>> pair : NTtoNT.entrySet()) {
            long key = pair.getKey();
            if (key > Parser.MASK) {
                int slot = slot(key);
                while (pairRules[slot] != null) {
                    slot = (slot + 1) & (size - 1);
                }
                pairKeys[slot] = key;
                pairRules[slot] = toArray(pair.getValue());
            }
        }
    }

    /**
     * Returns a grammar that is part of jgoslin. It is read on first use only.
     *
     * @param resourceName the resource name of the grammar
     * @return the grammar, shared by all callers
     */
    static Grammar ofResource(String resourceName) {
        return DEFAULT_GRAMMARS.computeIfAbsent(resourceName, name -> new GrammarReader(StringFunctions.getResourceAsString(name)).grammar);
    }

    /**
     * Returns whether the rule has a name in the grammar and fires events.
     *
     * @param rule the index of a rule, or the key of a rule pair, which has no
     * name
     */
    boolean isNamed(long rule) {
        return rule < preEvents.length && preEvents[(int) rule] != null;
    }

    /**
     * Returns the event name of a named rule.
     */
    String preEvent(long rule) {
        return preEvents[(int) rule];
    }

    String postEvent(long rule) {
        return postEvents[(int) rule];
    }

    /**
     * Returns the rules that produce the given character, or null if the
     * grammar does not contain it.
     */
    int[] rulesOf(char terminal) {
        return terminalRules.get(terminal);
    }

    /**
     * Returns the rules that produce the given pair of rules. The pair must be
     * set in {@link #rightPair}.
     */
    int[] rulesOf(int leftRule, int rightRule) {
        long key = ((long) leftRule << Parser.SHIFT) | rightRule;
        int slot = slot(key);
        while (pairKeys[slot] != key) {
            slot = (slot + 1) & (pairKeys.length - 1);
        }
        return pairRules[slot];
    }

    private int slot(long key) {
        return (int) ((key * 0x9E3779B97F4A7C15L) >>> 32) & (pairKeys.length - 1);
    }

    private static int[] toArray(Set<Long> rules) {
        return rules.stream().mapToInt(Long::intValue).toArray();
    }

    /**
     * Reads a grammar, but does not parse.
     */
    private static final class GrammarReader extends Parser<Object> {

        GrammarReader(String grammarContent) {
            super(grammarContent, StringFunctions.DEFAULT_QUOTE);
        }

        @Override
        public BaseParserEventHandler<Object> newEventHandler() {
            throw new UnsupportedOperationException();
        }
    }
}
