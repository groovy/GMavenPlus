package org.codehaus.gmavenplus.util;

import org.apache.maven.plugin.logging.Log;
import org.apache.maven.shared.model.fileset.FileSet;
import org.codehaus.gmavenplus.groovyworkarounds.GroovyDocTemplateInfo;
import org.codehaus.gmavenplus.model.GroovyCompileConfiguration;
import org.codehaus.gmavenplus.model.GroovyDocConfiguration;
import org.codehaus.gmavenplus.model.GroovyStubConfiguration;
import org.codehaus.gmavenplus.model.internal.Version;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.File;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for the GroovyCompiler class.
 */
public class GroovyCompilerTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Mock
    private Log log;

    @Mock
    private ClassWrangler classWrangler;

    private TestGroovyCompiler compiler;

    @Before
    public void setup() {
        MockitoAnnotations.openMocks(this);
    }

    private void setupCompiler(String groovyVersion) {
        doReturn(groovyVersion).when(classWrangler).getGroovyVersionString();
        doReturn(Version.parseFromString(groovyVersion)).when(classWrangler).getGroovyVersion();
        doReturn(false).when(classWrangler).isGroovyIndy();
        compiler = new TestGroovyCompiler(classWrangler, log);
    }

    private void setupCompiler(String groovyVersion, boolean indy) {
        doReturn(groovyVersion).when(classWrangler).getGroovyVersionString();
        doReturn(Version.parseFromString(groovyVersion)).when(classWrangler).getGroovyVersion();
        doReturn(indy).when(classWrangler).isGroovyIndy();
        compiler = new TestGroovyCompiler(classWrangler, log);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava6WithUnsupportedGroovy() {
        setupCompiler("2.1.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("1.6");
    }

    @Test
    public void testJava6WithSupportedGroovy() {
        setupCompiler("2.1.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("1.6");
        compiler.verifyGroovyVersionSupportsTargetBytecode("6");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava7WithUnsupportedGroovy() {
        setupCompiler("2.1.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("1.7");
    }

    @Test
    public void testJava7WithSupportedGroovy() {
        setupCompiler("2.1.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("1.7");
        compiler.verifyGroovyVersionSupportsTargetBytecode("7");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava8WithUnsupportedGroovy() {
        setupCompiler("2.3.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("1.8");
    }

    @Test
    public void testJava8WithSupportedGroovy() {
        setupCompiler("2.3.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("1.8");
        compiler.verifyGroovyVersionSupportsTargetBytecode("8");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava9WithUnsupportedGroovy2_5() {
        setupCompiler("2.5.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test
    public void testJava9WithSupportedGroovy2_5() {
        setupCompiler("2.5.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
        compiler.verifyGroovyVersionSupportsTargetBytecode("1.9");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava9WithUnsupportedGroovy2_6() {
        setupCompiler("2.6.0-alpha-3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test
    public void testJava9WithSupportedGroovy2_6() {
        setupCompiler("2.6.0-alpha-4");
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava9WithUnsupportedGroovy3() {
        setupCompiler("3.0.0-alpha-1");
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test
    public void testJava9WithSupportedGroovy3() {
        setupCompiler("3.0.0-alpha-2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava9WithUnsupportedGroovyIndy() {
        setupCompiler("2.5.2", true);
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test
    public void testJava9WithSupportedGroovyIndy() {
        setupCompiler("2.5.3", true);
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava9WithUnsupportedGroovy3Indy() {
        setupCompiler("3.0.0-alpha-3", true);
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test
    public void testJava9WithSupportedGroovy3Indy() {
        setupCompiler("3.0.0-alpha-4", true);
        compiler.verifyGroovyVersionSupportsTargetBytecode("9");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava10WithUnsupportedGroovy() {
        setupCompiler("2.5.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("10");
    }

    @Test
    public void testJava10WithSupportedGroovy() {
        setupCompiler("2.5.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("10");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava10WithUnsupportedGroovy3() {
        setupCompiler("3.0.0-alpha-3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("10");
    }

    @Test
    public void testJava10WithSupportedGroovy3() {
        setupCompiler("3.0.0-alpha-4");
        compiler.verifyGroovyVersionSupportsTargetBytecode("10");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava11WithUnsupportedGroovy() {
        setupCompiler("2.5.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("11");
    }

    @Test
    public void testJava11WithSupportedGroovy() {
        setupCompiler("2.5.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("11");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava11WithUnsupportedGroovy3() {
        setupCompiler("3.0.0-alpha-3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("11");
    }

    @Test
    public void testJava11WithSupportedGroovy3() {
        setupCompiler("3.0.0-alpha-4");
        compiler.verifyGroovyVersionSupportsTargetBytecode("11");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava12WithUnsupportedGroovy() {
        setupCompiler("2.5.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("12");
    }

    @Test
    public void testJava12WithSupportedGroovy() {
        setupCompiler("2.5.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("12");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava12WithUnsupportedGroovy3() {
        setupCompiler("3.0.0-alpha-3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("12");
    }

    @Test
    public void testJava12WithSupportedGroovy3() {
        setupCompiler("3.0.0-alpha-4");
        compiler.verifyGroovyVersionSupportsTargetBytecode("12");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava13WithUnsupportedGroovy() {
        setupCompiler("2.5.6");
        compiler.verifyGroovyVersionSupportsTargetBytecode("13");
    }

    @Test
    public void testJava13WithSupportedGroovy() {
        setupCompiler("2.5.7");
        compiler.verifyGroovyVersionSupportsTargetBytecode("13");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava13WithUnsupportedGroovy3() {
        setupCompiler("3.0.0-alpha-4");
        compiler.verifyGroovyVersionSupportsTargetBytecode("13");
    }

    @Test
    public void testJava13WithSupportedGroovy3() {
        setupCompiler("3.0.0-beta-1");
        compiler.verifyGroovyVersionSupportsTargetBytecode("13");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava14WithUnsupportedGroovy() {
        setupCompiler("3.0.0-beta-1");
        compiler.verifyGroovyVersionSupportsTargetBytecode("14");
    }

    @Test
    public void testJava14WithSupportedGroovy() {
        setupCompiler("3.0.0-beta-2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("14");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava15WithUnsupportedGroovy() {
        setupCompiler("3.0.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("15");
    }

    @Test
    public void testJava15WithSupportedGroovy() {
        setupCompiler("3.0.3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("15");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava16WithUnsupportedGroovy() {
        setupCompiler("3.0.5");
        compiler.verifyGroovyVersionSupportsTargetBytecode("16");
    }

    @Test
    public void testJava16WithSupportedGroovy() {
        setupCompiler("3.0.6");
        compiler.verifyGroovyVersionSupportsTargetBytecode("16");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava17WithUnsupportedGroovy() {
        setupCompiler("3.0.7");
        compiler.verifyGroovyVersionSupportsTargetBytecode("17");
    }

    @Test
    public void testJava17WithSupportedGroovy() {
        setupCompiler("3.0.8");
        compiler.verifyGroovyVersionSupportsTargetBytecode("17");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava17WithUnsupportedGroovy4() {
        setupCompiler("4.0.0-alpha-2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("17");
    }

    @Test
    public void testJava17WithSupportedGroovy4() {
        setupCompiler("4.0.0-alpha-3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("17");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava18WithUnsupportedGroovy() {
        setupCompiler("4.0.0-alpha-3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("18");
    }

    @Test
    public void testJava18WithSupportedGroovy() {
        setupCompiler("4.0.0-beta-1");
        compiler.verifyGroovyVersionSupportsTargetBytecode("18");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava19WithUnsupportedGroovy() {
        setupCompiler("4.0.1");
        compiler.verifyGroovyVersionSupportsTargetBytecode("19");
    }

    @Test
    public void testJava19WithSupportedGroovy() {
        setupCompiler("4.0.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("19");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava20WithUnsupportedGroovy() {
        setupCompiler("4.0.5");
        compiler.verifyGroovyVersionSupportsTargetBytecode("20");
    }

    @Test
    public void testJava20WithSupportedGroovy() {
        setupCompiler("4.0.6");
        compiler.verifyGroovyVersionSupportsTargetBytecode("20");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava21WithUnsupportedGroovy() {
        setupCompiler("4.0.10");
        compiler.verifyGroovyVersionSupportsTargetBytecode("21");
    }

    @Test
    public void testJava21WithSupportedGroovy() {
        setupCompiler("4.0.11");
        compiler.verifyGroovyVersionSupportsTargetBytecode("21");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava22WithUnsupportedGroovy() {
        setupCompiler("4.0.15");
        compiler.verifyGroovyVersionSupportsTargetBytecode("22");
    }

    @Test
    public void testJava22WithSupportedGroovy() {
        setupCompiler("4.0.16");
        compiler.verifyGroovyVersionSupportsTargetBytecode("22");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava22WithUnsupportedGroovy5() {
        setupCompiler("5.0.0-alpha-2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("22");
    }

    @Test
    public void testJava22WithSupportedGroovy5() {
        setupCompiler("5.0.0-alpha-3");
        compiler.verifyGroovyVersionSupportsTargetBytecode("22");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava23WithUnsupportedGroovy() {
        setupCompiler("4.0.20");
        compiler.verifyGroovyVersionSupportsTargetBytecode("23");
    }

    @Test
    public void testJava23WithSupportedGroovy() {
        setupCompiler("4.0.21");
        compiler.verifyGroovyVersionSupportsTargetBytecode("23");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava23WithUnsupportedGroovy5() {
        setupCompiler("5.0.0-alpha-7");
        compiler.verifyGroovyVersionSupportsTargetBytecode("23");
    }

    @Test
    public void testJava23WithSupportedGroovy5() {
        setupCompiler("5.0.0-alpha-8");
        compiler.verifyGroovyVersionSupportsTargetBytecode("23");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava24WithUnsupportedGroovy() {
        setupCompiler("4.0.23");
        compiler.verifyGroovyVersionSupportsTargetBytecode("24");
    }

    @Test
    public void testJava24WithSupportedGroovy() {
        setupCompiler("4.0.24");
        compiler.verifyGroovyVersionSupportsTargetBytecode("24");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava24WithUnsupportedGroovy5() {
        setupCompiler("5.0.0-alpha-10");
        compiler.verifyGroovyVersionSupportsTargetBytecode("24");
    }

    @Test
    public void testJava24WithSupportedGroovy5() {
        setupCompiler("5.0.0-alpha-11");
        compiler.verifyGroovyVersionSupportsTargetBytecode("24");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava25WithUnsupportedGroovy() {
        setupCompiler("4.0.26");
        compiler.verifyGroovyVersionSupportsTargetBytecode("25");
    }

    @Test
    public void testJava25WithSupportedGroovy() {
        setupCompiler("4.0.27");
        compiler.verifyGroovyVersionSupportsTargetBytecode("25");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testJava25WithUnsupportedGroovy5() {
        setupCompiler("5.0.0-alpha-12");
        compiler.verifyGroovyVersionSupportsTargetBytecode("25");
    }

    @Test
    public void testJava25WithSupportedGroovy5() {
        setupCompiler("5.0.0-alpha-13");
        compiler.verifyGroovyVersionSupportsTargetBytecode("25");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testUnrecognizedJava() {
        setupCompiler("2.1.2");
        compiler.verifyGroovyVersionSupportsTargetBytecode("unknown");
    }

    @Test
    public void testBytecodeTranslation() {
        Map<String, String> expectedTranslations = new LinkedHashMap<>();
        expectedTranslations.put("5", "1.5");
        expectedTranslations.put("6", "1.6");
        expectedTranslations.put("7", "1.7");
        expectedTranslations.put("8", "1.8");
        expectedTranslations.put("1.9", "9");
        for (Map.Entry<String, String> entry : expectedTranslations.entrySet()) {
            String javacVersion = entry.getKey();
            String expectedGroovycVersion = entry.getValue();
            assertEquals(expectedGroovycVersion, GroovyCompiler.translateJavacTargetToTargetBytecode(javacVersion));
        }
    }

    @Test
    public void testUsesAntPathForGroovyDoc() {
        setupCompiler("1.5.7");
        assertFalse(compiler.usesAntPathForGroovyDoc());
        setupCompiler("1.5.8");
        assertTrue(compiler.usesAntPathForGroovyDoc());
        setupCompiler("1.6-RC-1");
        assertTrue(compiler.usesAntPathForGroovyDoc());
        setupCompiler("1.6-RC-2");
        assertFalse(compiler.usesAntPathForGroovyDoc());
        setupCompiler("1.6.0");
        assertFalse(compiler.usesAntPathForGroovyDoc());
    }

    @Test
    public void testGenerateGroovyDocSkipsWhenAntMissingForAntPathVersions() throws Exception {
        for (String version : Arrays.asList("1.5.8", "1.6-RC-1")) {
            MockitoAnnotations.openMocks(this);
            setupCompiler(version);
            doThrow(new ClassNotFoundException("org.apache.tools.ant.types.Path"))
                    .when(classWrangler).getClass("org.apache.tools.ant.types.Path");
            doReturn(FakeAntProject.class).when(classWrangler).getClass("org.apache.tools.ant.Project");

            FileSet fs = new FileSet();
            fs.setDirectory(tempFolder.getRoot().getAbsolutePath());
            GroovyDocConfiguration config = new GroovyDocConfiguration(new FileSet[]{fs}, Collections.emptyList(), tempFolder.newFolder("out-" + version));

            org.junit.Assert.assertFalse(compiler.generateGroovyDocIfSupported(config));

            verify(log).warn(contains("requires Apache Ant"));
            verify(classWrangler, never()).getClass("org.codehaus.groovy.tools.groovydoc.GroovyDocTool");
        }
    }

    @Test
    public void testCreateAndPerformGroovyDocWithAntPath() throws Exception {
        setupCompiler("1.5.8");
        doReturn(FakeAntProject.class).when(classWrangler).getClass("org.apache.tools.ant.Project");
        doReturn(FakeAntPath.class).when(classWrangler).getClass("org.apache.tools.ant.types.Path");

        File dir1 = tempFolder.newFolder("src1");
        File dir2 = tempFolder.newFolder("src2");
        File outDir = tempFolder.newFolder("docOut");
        GroovyDocConfiguration config = new GroovyDocConfiguration(new FileSet[0], Collections.emptyList(), outDir);
        GroovyDocTemplateInfo templateInfo = new GroovyDocTemplateInfo(Version.parseFromString("1.5.8"));
        FakeResourceManager resourceManager = new FakeResourceManager();

        Object tool = compiler.createGroovyDocTool(
                FakeAntGroovyDocTool.class,
                FakeResourceManager.class,
                new Properties(),
                resourceManager,
                Arrays.asList(dir1.getAbsolutePath(), dir2.getAbsolutePath()),
                templateInfo,
                Collections.emptyList(),
                config
        );

        assertNotNull(tool);
        FakeAntGroovyDocTool antTool = (FakeAntGroovyDocTool) tool;
        assertEquals(Arrays.asList(dir1, dir2), antTool.sourcepath.locations);

        List<String> sources = Arrays.asList("com/example/Foo.groovy", "com/example/Bar.java");
        compiler.performGroovyDocGeneration(outDir, FakeAntGroovyDocTool.class, FakeOutputTool.class, new FakeOutputTool(), sources, antTool);

        assertEquals(sources, antTool.addedFiles);
        assertEquals(outDir.getAbsolutePath(), antTool.renderedDestDir);
    }

    @Test
    public void testCompileSkipsWhenGroovyOlderThanMinimumVersion() throws Exception {
        setupCompiler("1.1-rc-3");
        File src = tempFolder.newFile("Unsupported.groovy");
        GroovyCompileConfiguration config = new GroovyCompileConfiguration(
                Collections.singleton(src),
                Collections.emptyList(),
                tempFolder.newFolder("compileOut")
        );

        assertFalse(compiler.compileIfSupported(config));
        assertFalse(compiler.generateStubsIfSupported(new GroovyStubConfiguration(
                Collections.singleton(src), Collections.emptyList(), tempFolder.newFolder("stubOut"))));

        verify(log).error(contains("doesn't support compilation"));
        verify(classWrangler, never()).getClass("org.codehaus.groovy.control.CompilerConfiguration");
    }

    @Test
    public void testGenerateGroovyDocSkipsWhenGroovyOlderThanMinimumVersion() throws Exception {
        setupCompiler("1.1-rc-3");
        FileSet fs = new FileSet();
        fs.setDirectory(tempFolder.getRoot().getAbsolutePath());
        GroovyDocConfiguration config = new GroovyDocConfiguration(
                new FileSet[]{fs},
                Collections.emptyList(),
                tempFolder.newFolder("unsupportedDocOut")
        );

        org.junit.Assert.assertFalse(compiler.generateGroovyDocIfSupported(config));

        verify(log).error(contains("doesn't support GroovyDoc"));
        verify(classWrangler, never()).getClass("org.codehaus.groovy.tools.groovydoc.GroovyDocTool");
    }

    @Test
    public void testSupportsStubGeneration() {
        setupCompiler("1.1-rc-3");
        assertFalse(compiler.supportsStubGeneration());
        setupCompiler("1.5.0");
        assertTrue(compiler.supportsStubGeneration());
        setupCompiler("1.8.1");
        assertTrue(compiler.supportsStubGeneration());
        setupCompiler("1.8.2");
        assertTrue(compiler.supportsStubGeneration());
    }

    @Test
    public void testNeedsLegacyStubGeneration() {
        for (String legacy : Arrays.asList("1.5.0", "1.5.8", "1.6.9", "1.7.0", "1.7.3", "1.7.10", "1.8.0-beta-1", "1.8.0", "1.8.1", "1.9-beta-1", "1.9.0-beta-1", "1.9.0-beta-2")) {
            setupCompiler(legacy);
            assertTrue("Expected legacy stub generation for " + legacy, compiler.needsLegacyStubGeneration());
        }
        for (String modern : Arrays.asList("1.7.11", "1.8.2", "1.8.9", "1.9.0-beta-3", "1.9-beta-3", "2.0.0", "2.5.23", "3.0.25", "4.0.31", "5.0.6")) {
            setupCompiler(modern);
            assertFalse("Expected standard stub generation for " + modern, compiler.needsLegacyStubGeneration());
        }
    }

    @Test
    public void testGenerateLegacyStubsRunsConversionThenResolveThenGenerate() throws Exception {
        for (String version : Arrays.asList("1.5.7", "1.8.1", "1.9-beta-2")) {
            MockitoAnnotations.openMocks(this);
            setupCompiler(version);
            FakeLegacyStubEnv.reset();

            doReturn(FakeCompilerConfiguration.class).when(classWrangler).getClass("org.codehaus.groovy.control.CompilerConfiguration");
            doReturn(FakeCompilationUnit.class).when(classWrangler).getClass("org.codehaus.groovy.control.CompilationUnit");
            doReturn(FakeGroovyClassLoader.class).when(classWrangler).getClass("groovy.lang.GroovyClassLoader");
            doReturn(FakePhases.class).when(classWrangler).getClass("org.codehaus.groovy.control.Phases");
            doReturn(FakeSourceUnit.class).when(classWrangler).getClass("org.codehaus.groovy.control.SourceUnit");
            doReturn(FakeClassNode.class).when(classWrangler).getClass("org.codehaus.groovy.ast.ClassNode");
            doReturn(FakeVariableScopeVisitor.class).when(classWrangler).getClass("org.codehaus.groovy.classgen.VariableScopeVisitor");
            doReturn(FakeJavaAwareResolveVisitor.class).when(classWrangler).getClass("org.codehaus.groovy.tools.javac.JavaAwareResolveVisitor");
            doReturn(FakeJavaStubGenerator.class).when(classWrangler).getClass("org.codehaus.groovy.tools.javac.JavaStubGenerator");
            doReturn(getClass().getClassLoader()).when(classWrangler).getClassLoader();

            File src1 = tempFolder.newFile("A-" + version + ".groovy");
            File src2 = tempFolder.newFile("B-" + version + ".groovy");
            File outDir = new File(tempFolder.getRoot(), "stubs-" + version);
            Set<File> stubSources = new LinkedHashSet<>(Arrays.asList(src1, src2));

            GroovyStubConfiguration config = new GroovyStubConfiguration(stubSources, Collections.emptyList(), outDir);
            config.setTargetBytecode("1.5");

            assertTrue(compiler.generateStubsIfSupported(config));

            assertTrue(outDir.isDirectory());
            assertEquals(Integer.valueOf(FakePhases.CONVERSION), FakeLegacyStubEnv.compiledThroughPhase);
            assertEquals(outDir, FakeLegacyStubEnv.stubOutputDir);
            assertFalse(FakeLegacyStubEnv.requireSuperResolved);
            assertTrue(FakeLegacyStubEnv.useJava5);
            assertEquals(
                    Arrays.asList(
                            "scope:" + src1.getName(),
                            "resolve:" + src1.getName(),
                            "scope:" + src2.getName(),
                            "resolve:" + src2.getName(),
                            "generate:" + src1.getName(),
                            "generate:" + src2.getName()
                    ),
                    FakeLegacyStubEnv.events
            );
            verify(classWrangler, never()).getClass("org.codehaus.groovy.tools.javac.JavaStubCompilationUnit");
        }
    }

    @Test
    public void testGetDefaultTargetBytecodeByGroovyVersion() {
        Map<String, String> expectedDefaults = new LinkedHashMap<>();
        expectedDefaults.put("1.5.0", "1.5");
        expectedDefaults.put("1.8.2", "1.5");
        expectedDefaults.put("2.1.2", "1.5");
        expectedDefaults.put("2.1.3", "1.7");
        expectedDefaults.put("2.3.2", "1.7");
        expectedDefaults.put("2.3.3", "1.8");
        expectedDefaults.put("2.5.23", "1.8");
        expectedDefaults.put("3.0.25", "1.8");
        expectedDefaults.put("4.0.31", "1.8");
        expectedDefaults.put("5.0.0-alpha-1", "11");
        expectedDefaults.put("5.0.6", "11");
        expectedDefaults.put("6.0.0-alpha-1", "17");
        expectedDefaults.put("6.0.2", "17");
        for (Map.Entry<String, String> entry : expectedDefaults.entrySet()) {
            setupCompiler(entry.getKey());
            String defaultBytecode = compiler.getDefaultTargetBytecode();
            assertEquals("Groovy " + entry.getKey(), entry.getValue(), defaultBytecode);
            compiler.verifyGroovyVersionSupportsTargetBytecode(defaultBytecode);
        }
    }

    @Test
    public void testResolveEffectiveTargetBytecode() {
        setupCompiler("5.0.6");
        assertEquals("11", compiler.resolveEffectiveTargetBytecode(null));
        assertEquals("11", compiler.resolveEffectiveTargetBytecode(" "));
        assertEquals("21", compiler.resolveEffectiveTargetBytecode("21"));
    }

    protected static class TestGroovyCompiler extends GroovyCompiler {
        public TestGroovyCompiler(ClassWrangler classWrangler, Log log) {
            super(classWrangler, log);
        }

        @Override
        public void verifyGroovyVersionSupportsTargetBytecode(String targetBytecode) {
            super.verifyGroovyVersionSupportsTargetBytecode(targetBytecode);
        }
    }

    public static class FakeAntProject {
        public FakeAntProject() {
        }
    }

    public static class FakeAntPath {
        final List<File> locations = new ArrayList<>();

        public FakeAntPath(FakeAntProject project) {
        }

        public FakePathElement createPathElement() {
            return new FakePathElement(locations);
        }
    }

    public static class FakePathElement {
        private final List<File> locations;

        FakePathElement(List<File> locations) {
            this.locations = locations;
        }

        public void setLocation(File file) {
            locations.add(file);
        }
    }

    public static class FakeResourceManager {
    }

    public static class FakeOutputTool {
    }

    public static class FakeAntGroovyDocTool {
        final FakeAntPath sourcepath;
        List<String> addedFiles;
        String renderedDestDir;

        public FakeAntGroovyDocTool(FakeResourceManager resourceManager, FakeAntPath sourcepath, String[] docTemplates, String[] packageTemplates, String[] classTemplates, List<?> links) {
            this.sourcepath = sourcepath;
        }

        public void add(List<String> filenames) {
            this.addedFiles = filenames;
        }

        public void renderToOutput(FakeOutputTool output, String destdir) {
            this.renderedDestDir = destdir;
        }
    }

    public static class FakeLegacyStubEnv {
        static final List<String> events = new ArrayList<>();
        static Integer compiledThroughPhase;
        static File stubOutputDir;
        static boolean requireSuperResolved;
        static boolean useJava5;

        static void reset() {
            events.clear();
            compiledThroughPhase = null;
            stubOutputDir = null;
            requireSuperResolved = true;
            useJava5 = false;
        }
    }

    public static class FakeCompilerConfiguration {
        private String targetBytecode = "1.5";

        public void setDebug(boolean debug) {
        }

        public void setVerbose(boolean verbose) {
        }

        public void setWarningLevel(int warningLevel) {
        }

        public void setTolerance(int tolerance) {
        }

        public void setTargetBytecode(String targetBytecode) {
            this.targetBytecode = targetBytecode;
        }

        public String getTargetBytecode() {
            return targetBytecode;
        }

        public void setSourceEncoding(String sourceEncoding) {
        }

        public void setJointCompilationOptions(Map<String, Object> options) {
        }
    }

    public static class FakeGroovyClassLoader {
        public FakeGroovyClassLoader(ClassLoader parent) {
        }

        public FakeGroovyClassLoader(ClassLoader parent, FakeCompilerConfiguration config) {
        }
    }

    public static class FakePhases {
        public static final int CONVERSION = 3;
    }

    public static class FakeSourceUnit {
        final String name;

        FakeSourceUnit(String name) {
            this.name = name;
        }
    }

    public static class FakeClassNode {
        final String name;

        FakeClassNode(String name) {
            this.name = name;
        }
    }

    public static class FakeModuleNode {
        private final FakeSourceUnit sourceUnit;
        private final List<FakeClassNode> classes;

        FakeModuleNode(File file) {
            this.sourceUnit = new FakeSourceUnit(file.getName());
            this.classes = Collections.singletonList(new FakeClassNode(file.getName()));
        }

        public FakeSourceUnit getContext() {
            return sourceUnit;
        }

        public List<FakeClassNode> getClasses() {
            return classes;
        }
    }

    public static class FakeCompileUnit {
        private final List<FakeModuleNode> modules;

        FakeCompileUnit(List<FakeModuleNode> modules) {
            this.modules = modules;
        }

        public List<FakeModuleNode> getModules() {
            return modules;
        }
    }

    public static class FakeCompilationUnit {
        private final List<FakeModuleNode> modules = new ArrayList<>();

        public FakeCompilationUnit(FakeCompilerConfiguration config, CodeSource codeSource, FakeGroovyClassLoader loader) {
        }

        public FakeCompilationUnit(FakeCompilerConfiguration config, CodeSource codeSource, FakeGroovyClassLoader loader, FakeGroovyClassLoader transformLoader) {
        }

        public void addSource(File file) {
            modules.add(new FakeModuleNode(file));
        }

        public void compile(int throughPhase) {
            FakeLegacyStubEnv.compiledThroughPhase = throughPhase;
        }

        public FakeCompileUnit getAST() {
            return new FakeCompileUnit(modules);
        }
    }

    public static class FakeVariableScopeVisitor {
        public FakeVariableScopeVisitor(FakeSourceUnit sourceUnit) {
        }

        public void visitClass(FakeClassNode node) {
            FakeLegacyStubEnv.events.add("scope:" + node.name);
        }
    }

    public static class FakeJavaAwareResolveVisitor {
        public FakeJavaAwareResolveVisitor(FakeCompilationUnit cu) {
        }

        public void startResolving(FakeClassNode node, FakeSourceUnit sourceUnit) {
            FakeLegacyStubEnv.events.add("resolve:" + node.name);
        }
    }

    public static class FakeJavaStubGenerator {
        public FakeJavaStubGenerator(File outputPath, boolean requireSuperResolved, boolean java5) {
            FakeLegacyStubEnv.stubOutputDir = outputPath;
            FakeLegacyStubEnv.requireSuperResolved = requireSuperResolved;
            FakeLegacyStubEnv.useJava5 = java5;
        }

        public void generateClass(FakeClassNode node) {
            FakeLegacyStubEnv.events.add("generate:" + node.name);
        }
    }
}
