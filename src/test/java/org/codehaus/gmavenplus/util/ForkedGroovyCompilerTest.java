package org.codehaus.gmavenplus.util;

import org.apache.maven.shared.model.fileset.FileSet;
import org.codehaus.gmavenplus.model.GroovyCompileConfiguration;
import org.codehaus.gmavenplus.model.GroovyDocConfiguration;
import org.codehaus.gmavenplus.model.GroovyStubConfiguration;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.PrintStream;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for the ForkedGroovyCompiler class.
 *
 * @author Keegan Witt
 */
public class ForkedGroovyCompilerTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private PrintStream originalErr;
    private ByteArrayOutputStream errContent;
    private ClassLoader originalContextClassLoader;

    @Before
    public void setup() {
        originalErr = System.err;
        errContent = new ByteArrayOutputStream();
        System.setErr(new PrintStream(errContent));
        originalContextClassLoader = Thread.currentThread().getContextClassLoader();
    }

    @After
    public void tearDown() {
        System.setErr(originalErr);
        Thread.currentThread().setContextClassLoader(originalContextClassLoader);
    }

    @Test
    public void testRunNoArgs() {
        assertEquals(1, ForkedGroovyCompiler.run(new String[0]));
        assertTrue(errContent.toString().contains("Usage:"));
    }

    @Test
    public void testRunTooManyArgs() {
        assertEquals(1, ForkedGroovyCompiler.run(new String[]{"arg1", "arg2"}));
        assertTrue(errContent.toString().contains("Usage:"));
    }

    @Test
    public void testRunFileNotFound() {
        assertEquals(1, ForkedGroovyCompiler.run(new String[]{"non-existent-file"}));
    }

    @Test
    public void testRunInvalidFileContent() throws IOException {
        File tempFile = temporaryFolder.newFile("invalid-config");
        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write("not a serialized object".getBytes());
        }

        assertEquals(1, ForkedGroovyCompiler.run(new String[]{tempFile.getAbsolutePath()}));
    }

    @Test
    public void testRunUnknownConfigurationType() throws IOException {
        File tempFile = temporaryFolder.newFile("unknown-config");
        serializeConfiguration("just a string", tempFile);

        assertEquals(1, ForkedGroovyCompiler.run(new String[]{tempFile.getAbsolutePath()}));
    }

    @Test
    public void testRunCompileSkippedWithoutSources() throws IOException {
        File tempFile = temporaryFolder.newFile("compile-config");
        GroovyCompileConfiguration config = new GroovyCompileConfiguration(Collections.emptySet(), Collections.emptyList(), temporaryFolder.newFolder());
        serializeConfiguration(config, tempFile);

        assertEquals(ForkedGroovyCompiler.SKIPPED, ForkedGroovyCompiler.run(new String[]{tempFile.getAbsolutePath()}));
    }

    @Test
    public void testRunStubSkippedWithoutSources() throws IOException {
        File tempFile = temporaryFolder.newFile("stub-config");
        GroovyStubConfiguration config = new GroovyStubConfiguration(Collections.emptySet(), Collections.emptyList(), temporaryFolder.newFolder());
        serializeConfiguration(config, tempFile);

        assertEquals(ForkedGroovyCompiler.SKIPPED, ForkedGroovyCompiler.run(new String[]{tempFile.getAbsolutePath()}));
    }

    @Test
    public void testRunDocSkippedWithoutSources() throws IOException {
        File tempFile = temporaryFolder.newFile("doc-config");
        GroovyDocConfiguration config = new GroovyDocConfiguration(new FileSet[0], Collections.emptyList(), temporaryFolder.newFolder());
        serializeConfiguration(config, tempFile);

        assertEquals(ForkedGroovyCompiler.SKIPPED, ForkedGroovyCompiler.run(new String[]{tempFile.getAbsolutePath()}));
    }

    private void serializeConfiguration(Object config, File file) throws IOException {
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(file))) {
            oos.writeObject(config);
        }
    }

}
