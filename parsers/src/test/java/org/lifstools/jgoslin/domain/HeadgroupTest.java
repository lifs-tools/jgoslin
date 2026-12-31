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
package org.lifstools.jgoslin.domain;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.lifstools.jgoslin.parser.SwissLipidsParser;

/**
 * Tests for the lookup tables of {@link Headgroup}.
 */
public class HeadgroupTest {

    private static final int THREADS = 8;
    private static final int ROUNDS = 10;

    /**
     * Parses one name, called in a class loader of its own.
     */
    public static class ParseOneName implements Callable<String> {

        @Override
        public String call() {
            SwissLipidsParser parser = new SwissLipidsParser();
            return parser.parse("PC(16:0/18:1(9Z))", parser.newEventHandler(), true).getLipidString();
        }
    }

    /**
     * The lookup tables must be complete before any thread reads them. Each
     * round uses a new class loader, so that the static state of jgoslin is
     * initialized again, by several threads at the same time.
     */
    @Test
    public void testFirstNamesParsedConcurrently() throws Exception {
        List<String> names = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (int round = 0; round < ROUNDS; ++round) {
                try (URLClassLoader loader = new URLClassLoader(classPath(), ClassLoader.getPlatformClassLoader())) {
                    Class<?> task = loader.loadClass(ParseOneName.class.getName());
                    CyclicBarrier start = new CyclicBarrier(THREADS);
                    List<Future<String>> results = new ArrayList<>();
                    for (int i = 0; i < THREADS; ++i) {
                        Callable<?> parseOneName = (Callable<?>) task.getDeclaredConstructor().newInstance();
                        results.add(pool.submit(() -> {
                            start.await();
                            return (String) parseOneName.call();
                        }));
                    }
                    for (Future<String> result : results) {
                        names.add(result.get(30, TimeUnit.SECONDS));
                    }
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(Collections.nCopies(THREADS * ROUNDS, "PC 16:0/18:1(9Z)"), names);
    }

    @Test
    public void testLookupTablesMatchLipidClasses() {
        LipidClasses lipidClasses = LipidClasses.getInstance();
        assertEquals(lipidClasses.size(), Headgroup.ClassString.size());
        for (int i = 0; i < lipidClasses.size(); ++i) {
            LipidClassMeta lipidClass = lipidClasses.get(i);
            assertEquals(lipidClass.synonyms.get(0), Headgroup.getClassString(i));
            for (String synonym : lipidClass.synonyms) {
                // 'UNDEFINED' is the built-in first class and also defined in lipid-list.csv, the latter is used
                LipidClassMeta expected = "UNDEFINED".equals(synonym) ? lipidClasses.get(Headgroup.getClass(synonym)) : lipidClass;
                assertEquals(expected, lipidClasses.get(Headgroup.getClass(synonym)), synonym);
                assertEquals(expected.lipidCategory, Headgroup.getCategory(synonym), synonym);
            }
        }
    }

    @Test
    public void testUnknownHeadgroup() {
        assertEquals(LipidCategory.UNDEFINED, Headgroup.getCategory("not a head group"));
        assertEquals(LipidClasses.UNDEFINED_CLASS, Headgroup.getClass("not a head group"));
        assertEquals("UNDEFINED", Headgroup.getClassString(-1));
    }

    @Test
    public void testLookupTablesCannotBeChanged() {
        assertThrows(UnsupportedOperationException.class, () -> Headgroup.StringCategory.put("PC", LipidCategory.GL));
        assertThrows(UnsupportedOperationException.class, () -> Headgroup.StringClass.put("PC", 0));
        assertThrows(UnsupportedOperationException.class, () -> Headgroup.ClassString.put(0, "PC"));
        assertThrows(UnsupportedOperationException.class, () -> Headgroup.CategoryString.put(LipidCategory.GP, "GL"));
        assertThrows(UnsupportedOperationException.class, () -> Headgroup.exceptionHeadgroups.add("PC"));
    }

    private static URL[] classPath() throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            urls.add(new File(entry).toURI().toURL());
        }
        return urls.toArray(URL[]::new);
    }
}
