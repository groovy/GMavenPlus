package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.model.Build;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugin.descriptor.MojoDescriptor;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;
import org.apache.maven.toolchain.Toolchain;
import org.apache.maven.toolchain.ToolchainManager;
import org.codehaus.gmavenplus.model.IncludeClasspath;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Properties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import static java.util.Collections.emptyList;
import static org.mockito.Mockito.*;

/**
 * Unit tests for the AbstractGroovyDocMojo class.
 *
 * @author Rick Venutolo
 */
public class AbstractGroovyDocMojoTest {
    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Spy
    private TestMojo testMojo;

    @Mock
    private MojoExecution mojoExecution;

    @Mock
    private MojoDescriptor mojoDescriptor;

    @Mock
    private MavenProject project;

    @Mock
    private ToolchainManager toolchainManager;

    @Mock
    private MavenSession session;

    @Before
    public void setup() throws Exception {
        MockitoAnnotations.openMocks(this);
        testMojo.mojoExecution = mojoExecution;
        doReturn(mojoDescriptor).when(mojoExecution).getMojoDescriptor();
        testMojo.project = project;
        testMojo.toolchainManager = toolchainManager;
        testMojo.session = session;
        testMojo.windowTitle = "Groovy Documentation";
        testMojo.docTitle = "Groovy Documentation";
        testMojo.footer = "Groovy Documentation";
        testMojo.header = "Groovy Documentation";
        testMojo.scope = "private";
        doReturn(true).when(testMojo).performInProcessGroovyDocGeneration(any(org.codehaus.gmavenplus.model.GroovyDocConfiguration.class));
    }

    @Test
    public void testDontSkipGroovyDoc() throws Exception {
        testMojo.doGroovyDocGeneration(new FileSet[]{new FileSet()}, emptyList(), new File(""));
        verify(testMojo, times(1)).performInProcessGroovyDocGeneration(any(org.codehaus.gmavenplus.model.GroovyDocConfiguration.class));
    }

    @Test
    public void testSkipGroovyDoc() throws Exception {
        testMojo.skipGroovyDoc = true;
        testMojo.doGroovyDocGeneration(new FileSet[]{new FileSet()}, emptyList(), new File(""));
        verify(testMojo, never()).performInProcessGroovyDocGeneration(any(org.codehaus.gmavenplus.model.GroovyDocConfiguration.class));
    }

    @Test
    public void testSetupProperties() {
        testMojo.windowTitle = "windowTitle";
        testMojo.docTitle = "docTitle";
        testMojo.footer = "footer";
        testMojo.header = "header";
        testMojo.displayAuthor = true;
        testMojo.overviewFile = new File("overviewFile");
        testMojo.syntaxHighlighter = "syntaxHighlighter";
        testMojo.theme = "theme";
        testMojo.showInternal = true;
        testMojo.noIndex = true;
        testMojo.noDeprecatedList = true;
        testMojo.noHelp = true;
        testMojo.noTimestamp = true;
        testMojo.noVersionStamp = true;
        testMojo.processScripts = false;
        testMojo.includeMainForScripts = false;
        testMojo.charset = "charset";
        testMojo.fileEncoding = "fileEncoding";
        testMojo.addStylesheet = Arrays.asList(new File("style1.css"), new File("style2.css"));
        testMojo.scope = "public";

        Properties properties = testMojo.setupProperties();

        assertEquals("windowTitle", properties.getProperty("windowTitle"));
        assertEquals("docTitle", properties.getProperty("docTitle"));
        assertEquals("footer", properties.getProperty("footer"));
        assertEquals("header", properties.getProperty("header"));
        assertEquals("true", properties.getProperty("author"));
        assertEquals(testMojo.overviewFile.getAbsolutePath(), properties.getProperty("overviewFile"));
        assertEquals("syntaxHighlighter", properties.getProperty("syntaxHighlighter"));
        assertEquals("theme", properties.getProperty("theme"));
        assertEquals("true", properties.getProperty("showInternal"));
        assertEquals("true", properties.getProperty("noIndex"));
        assertEquals("true", properties.getProperty("noDeprecatedList"));
        assertEquals("true", properties.getProperty("noHelp"));
        assertEquals("false", properties.getProperty("timestamp"));
        assertEquals("false", properties.getProperty("versionStamp"));
        assertEquals("false", properties.getProperty("processScripts"));
        assertEquals("false", properties.getProperty("includeMainForScripts"));
        assertEquals("charset", properties.getProperty("charset"));
        assertEquals("fileEncoding", properties.getProperty("fileEncoding"));
        assertEquals("style1.css,style2.css", properties.getProperty("additionalStylesheets"));
        assertEquals("true", properties.getProperty("publicScope"));
    }

    @Test
    public void testDoGroovyDocGenerationSetsPreLanguage() throws Exception {
        testMojo.preLanguage = "groovy";
        testMojo.doGroovyDocGeneration(new FileSet[]{new FileSet()}, emptyList(), new File("output"));

        ArgumentCaptor<org.codehaus.gmavenplus.model.GroovyDocConfiguration> captor = ArgumentCaptor.forClass(org.codehaus.gmavenplus.model.GroovyDocConfiguration.class);
        verify(testMojo).performInProcessGroovyDocGeneration(captor.capture());
        assertEquals("groovy", captor.getValue().getPreLanguage());
    }

    @Test
    public void testDoGroovyDocGenerationCopiesAdditionalStylesheets() throws Exception {
        File sourceDir = tempFolder.newFolder("source");
        File outputDir = tempFolder.newFolder("output");
        File styleFile = new File(sourceDir, "style.css");
        styleFile.createNewFile();
        testMojo.addStylesheet = Arrays.asList(styleFile);

        testMojo.doGroovyDocGeneration(new FileSet[]{new FileSet()}, emptyList(), outputDir);

        assertTrue(new File(outputDir, "style.css").exists());
    }

    private FileSet[] incrementalRoots(File directory) throws Exception {
        Build build = new Build();
        build.setDirectory(tempFolder.newFolder("target").getAbsolutePath());
        when(project.getBuild()).thenReturn(build);
        testMojo.mojoExecution = null;
        testMojo.useIncrementalGroovyDoc = true;
        FileSet root = new FileSet();
        root.setDirectory(directory.getAbsolutePath());
        root.addInclude("**/*.groovy");
        root.addInclude("**/*.java");
        return new FileSet[]{root};
    }

    @Test
    public void regeneratesForContentAndOptionsButIgnoresStubs() throws Exception {
        File source = tempFolder.newFolder("source");
        FileSet[] roots = incrementalRoots(source);
        File output = tempFolder.newFolder("docs");
        File groovy = new File(source, "Example.groovy");
        File stub = new File(source, "Example.java");
        File java = new File(source, "Other.java");
        File pkg = new File(source, "package.html");
        testMojo.stylesheetFile = tempFolder.newFile("main.css");
        File extra = tempFolder.newFile("extra.css");
        testMojo.addStylesheet = Arrays.asList(extra);
        testMojo.overviewFile = tempFolder.newFile("overview.html");
        File[] files = {groovy, java, pkg, testMojo.overviewFile, testMojo.stylesheetFile, extra};
        for (File file : files) {
            Files.write(file.toPath(), new byte[]{65});
        }
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        Files.write(stub.toPath(), new byte[]{1});
        assertTrue(stub.setLastModified(0L));
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        int calls = 1;
        verify(testMojo, times(calls)).performInProcessGroovyDocGeneration(any());
        for (File file : files) {
            long modified = file.lastModified();
            Files.write(file.toPath(), new byte[]{66});
            assertTrue(file.setLastModified(modified));
            testMojo.doGroovyDocGeneration(roots, emptyList(), output);
            verify(testMojo, times(++calls)).performInProcessGroovyDocGeneration(any());
        }
        testMojo.theme = "dark";
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo, times(++calls)).performInProcessGroovyDocGeneration(any());
        Files.delete(groovy.toPath());
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        Files.write(stub.toPath(), new byte[]{2});
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo, times(calls + 2)).performInProcessGroovyDocGeneration(any());
        Files.delete(new File(output, "stylesheet.css").toPath());
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo, times(calls + 3)).performInProcessGroovyDocGeneration(any());
    }

    @Test
    public void tracksPluginTemplateResourcesOnlyWhenIncluded() throws Exception {
        FileSet[] roots = incrementalRoots(tempFolder.newFolder("src"));
        File output = tempFolder.newFolder("docs");
        File classes = tempFolder.newFolder("plugin");
        File template = new File(classes, "index.html");
        Artifact artifact = mock(Artifact.class);
        when(artifact.getFile()).thenReturn(classes);
        testMojo.pluginArtifacts = Arrays.asList(artifact);
        int calls = 0;
        for (IncludeClasspath mode : IncludeClasspath.values()) {
            testMojo.includeClasspath = mode;
            testMojo.doGroovyDocGeneration(roots, emptyList(), output);
            calls++;
            Files.write(template.toPath(), new byte[]{(byte) calls});
            testMojo.doGroovyDocGeneration(roots, emptyList(), output);
            if (mode != IncludeClasspath.PROJECT_ONLY) {
                calls++;
            }
            verify(testMojo, times(calls)).performInProcessGroovyDocGeneration(any());
        }
    }

    @Test
    public void skipsAndFailedCopiesAreRetried() throws Exception {
        FileSet[] roots = incrementalRoots(tempFolder.newFolder("src"));
        File output = tempFolder.newFolder("docs");
        doReturn(false, true).when(testMojo).performInProcessGroovyDocGeneration(any());
        testMojo.stylesheetFile = new File(output, "absent.css");
        for (int i = 0; i < 3; i++) {
            testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        }
        verify(testMojo, times(3)).performInProcessGroovyDocGeneration(any());
    }

    @Test
    public void failedStylesheetCopyRetainsOwnershipUntilRetry() throws Exception {
        File source = tempFolder.newFolder("source");
        FileSet[] roots = incrementalRoots(source);
        File output = tempFolder.newFolder("docs");
        File oldSource = new File(source, "Old.groovy");
        File oldPage = new File(output, "Old.html");
        File editedPage = new File(output, "Edited.html");
        File unrelated = new File(output, "site.css");
        Files.write(oldSource.toPath(), new byte[]{1});
        Files.write(unrelated.toPath(), new byte[]{1});
        testMojo.stylesheetFile = new File(source, "missing.css");
        doAnswer(invocation -> {
            if (oldSource.exists()) {
                Files.write(oldPage.toPath(), new byte[]{1});
                Files.write(editedPage.toPath(), new byte[]{1});
            }
            return true;
        }).when(testMojo).performInProcessGroovyDocGeneration(any());
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        assertTrue(oldPage.exists());
        Files.write(editedPage.toPath(), new byte[]{2});
        Files.delete(oldSource.toPath());
        Files.write(testMojo.stylesheetFile.toPath(), new byte[]{65});
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        assertFalse(oldPage.exists());
        assertTrue(editedPage.exists());
        assertTrue(unrelated.exists());
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo, times(2)).performInProcessGroovyDocGeneration(any());
    }

    @Test
    public void moduleTemplatesAndMissingToolchainExecutable() throws Exception {
        FileSet[] roots = incrementalRoots(tempFolder.newFolder("src"));
        File output = tempFolder.newFolder("docs");
        File module = tempFolder.newFolder("module");
        when(project.getBasedir()).thenReturn(module);
        Toolchain toolchain = mock(Toolchain.class);
        when(toolchainManager.getToolchainFromBuildContext("jdk", session)).thenReturn(toolchain);
        testMojo.defaultDocTemplates = new String[]{null, " ", "custom.html"};
        File template = new File(module, "custom.html");
        Files.write(template.toPath(), new byte[]{1});
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo).performInProcessGroovyDocGeneration(argThat(config ->
                Arrays.equals(config.getDefaultDocTemplates(), new String[]{"custom.html"})));
        Files.write(template.toPath(), new byte[]{2});
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo, times(2)).performInProcessGroovyDocGeneration(any());
        verify(testMojo, never()).performForkedGroovyDocGeneration(any(), any());
    }

    @Test
    public void sharesStateAcrossExecutionsAndPreservesSiteAssets() throws Exception {
        File source = tempFolder.newFolder("src");
        FileSet[] roots = incrementalRoots(source);
        File output = tempFolder.newFolder("site");
        File page = new File(output, "Example.html");
        File unrelated = new File(output, "site.css");
        Files.write(unrelated.toPath(), new byte[]{1});
        File groovy = new File(source, "Example.groovy");
        Files.write(groovy.toPath(), new byte[]{2});
        doAnswer(invocation -> {
            if (groovy.exists()) {
                Files.write(page.toPath(), new byte[]{3});
            }
            return true;
        }).when(testMojo).performInProcessGroovyDocGeneration(any());
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        testMojo.mojoExecution = mojoExecution;
        when(mojoDescriptor.getGoal()).thenReturn("groovydoc-jar");
        when(mojoExecution.getExecutionId()).thenReturn("package-docs");
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo).performInProcessGroovyDocGeneration(any());
        Files.delete(groovy.toPath());
        testMojo.doGroovyDocGeneration(roots, emptyList(), output);
        verify(testMojo, times(2)).performInProcessGroovyDocGeneration(any());
        assertTrue(unrelated.isFile());
        assertFalse(page.exists());
    }

    public static class TestMojo extends AbstractGroovyDocMojo {
        @Override
        public void execute() {
        }
    }

}
