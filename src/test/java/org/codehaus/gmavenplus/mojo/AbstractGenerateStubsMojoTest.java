package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Build;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugin.descriptor.MojoDescriptor;
import org.apache.maven.plugin.descriptor.PluginDescriptor;
import org.apache.maven.project.MavenProject;
import org.apache.maven.toolchain.Toolchain;
import org.apache.maven.toolchain.ToolchainManager;
import org.apache.maven.shared.model.fileset.FileSet;
import org.codehaus.gmavenplus.model.GroovyStubConfiguration;
import org.codehaus.gmavenplus.model.IncludeClasspath;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;


/**
 * Unit tests for the AbstractCompileMojo class.
 *
 * @author Keegan Witt
 */
public class AbstractGenerateStubsMojoTest {
    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private TestMojo testMojo;

    @Mock
    private MavenProject project;

    @Mock
    private FileSet fileSet;

    @Mock
    private File outputDirectory;

    @Before
    public void setup() {
        MockitoAnnotations.openMocks(this);
        doReturn("STUBBED_DIRECTORY").when(fileSet).getDirectory();
        doReturn(new String[]{"STUBBED_INCLUDES"}).when(fileSet).getIncludesArray();
        doReturn("STUBBED_STUBS_DIRECTORY").when(outputDirectory).getAbsolutePath();
        File mockBaseDir = mock(File.class);
        doReturn("STUBBED_BASEDIR").when(mockBaseDir).getAbsolutePath();
        doReturn(mockBaseDir).when(project).getBasedir();
        testMojo = new TestMojo();
        testMojo.project = project;
    }

    @Test
    public void testGetStubs() {
        Set<File> stubs = testMojo.getStubs(outputDirectory);
        assertEquals(0, stubs.size());
    }

    @Test
    public void testGroovyVersionSupportsActionTrue() {
        testMojo = new TestMojo("1.5.0");
        assertTrue(testMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testGroovyVersionSupportsActionFalse() {
        testMojo = new TestMojo("1.1-rc-3");
        assertFalse(testMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testResetStubModifiedDates() {
        File stub = mock(File.class);
        Set<File> stubs = new HashSet<>();
        stubs.add(stub);
        testMojo.resetStubModifiedDates(stubs);
        verify(stub, atLeastOnce()).setLastModified(anyLong());
    }

    @Test
    public void testIncrementalStubGenerationSkipsWhenUpToDateAndCleansStaleStubs() throws Exception {
        File buildDir = tempFolder.newFolder("target");
        File stubsDir = new File(buildDir, "generated-sources/groovy-stubs/main");
        stubsDir.mkdirs();
        File sourceFile = tempFolder.newFile("Widget.groovy");
        sourceFile.setLastModified(100_000L);

        CountingStubMojo mojo = new CountingStubMojo();
        Build build = mock(Build.class);
        doReturn(buildDir.getAbsolutePath()).when(build).getDirectory();
        doReturn(build).when(project).getBuild();
        mojo.project = project;
        PluginDescriptor pluginDescriptor = new PluginDescriptor();
        pluginDescriptor.setArtifactId("gmavenplus-plugin");
        MojoDescriptor mojoDescriptor = new MojoDescriptor();
        mojoDescriptor.setGoal("generateStubs");
        mojoDescriptor.setPluginDescriptor(pluginDescriptor);
        mojo.pluginDescriptor = pluginDescriptor;
        mojo.mojoExecution = new MojoExecution(mojoDescriptor, "default");
        mojo.useIncrementalCompilation = true;

        mojo.simulatedStubs = new String[]{"OldStub.java"};
        mojo.doStubGeneration(Collections.singleton(sourceFile), Collections.emptyList(), stubsDir);
        assertTrue(mojo.stubsGenerated);
        assertEquals(1, mojo.stubCount);
        File oldStub = new File(stubsDir, "OldStub.java");
        assertTrue(oldStub.isFile());
        mojo.resetStubModifiedDates(Collections.singleton(oldStub));

        mojo.doStubGeneration(Collections.singleton(sourceFile), Collections.emptyList(), stubsDir);
        assertFalse(mojo.stubsGenerated);
        assertEquals(1, mojo.stubCount);
        assertEquals(0L, oldStub.lastModified());

        sourceFile.setLastModified(200_000L);
        mojo.simulatedStubs = new String[]{"NewStub.java"};
        mojo.doStubGeneration(Collections.singleton(sourceFile), Collections.emptyList(), stubsDir);
        assertTrue(mojo.stubsGenerated);
        assertEquals(2, mojo.stubCount);
        assertFalse(oldStub.exists());
        assertTrue(new File(stubsDir, "NewStub.java").isFile());
    }

    @Test
    public void testIncrementalStubGenerationTracksPluginClasspathAndSessionReleaseProperty() throws Exception {
        File buildDir = tempFolder.newFolder("target-stub-plugin");
        File stubsDir = new File(buildDir, "generated-sources/groovy-stubs/main");
        stubsDir.mkdirs();
        File sourceFile = tempFolder.newFile("PluginStub.groovy");
        File groovyJar = tempFolder.newFile("groovy-stub-plugin.jar");
        Files.write(groovyJar.toPath(), "jar".getBytes(StandardCharsets.UTF_8));
        Artifact groovyArtifact = mock(Artifact.class);
        doReturn(groovyJar).when(groovyArtifact).getFile();

        CountingStubMojo mojo = new CountingStubMojo();
        Build build = mock(Build.class);
        doReturn(buildDir.getAbsolutePath()).when(build).getDirectory();
        doReturn(build).when(project).getBuild();
        mojo.project = project;
        MavenSession mavenSession = mock(MavenSession.class);
        Properties userProps = new Properties();
        userProps.setProperty("maven.compiler.release", "17");
        doReturn(userProps).when(mavenSession).getUserProperties();
        mojo.session = mavenSession;
        PluginDescriptor pluginDescriptor = new PluginDescriptor();
        pluginDescriptor.setArtifactId("gmavenplus-plugin");
        MojoDescriptor mojoDescriptor = new MojoDescriptor();
        mojoDescriptor.setGoal("generateStubs");
        mojoDescriptor.setPluginDescriptor(pluginDescriptor);
        mojo.pluginDescriptor = pluginDescriptor;
        mojo.mojoExecution = new MojoExecution(mojoDescriptor, "default");
        mojo.useIncrementalCompilation = true;
        mojo.includeClasspath = IncludeClasspath.PROJECT_AND_PLUGIN;
        mojo.pluginArtifacts = Collections.singletonList(groovyArtifact);
        mojo.simulatedStubs = new String[]{"PluginStub.java"};

        mojo.doStubGeneration(Collections.singleton(sourceFile), Collections.emptyList(), stubsDir);
        assertEquals(1, mojo.stubCount);

        mojo.doStubGeneration(Collections.singleton(sourceFile), Collections.emptyList(), stubsDir);
        assertEquals(1, mojo.stubCount);

        userProps.setProperty("maven.compiler.release", "21");
        mojo.doStubGeneration(Collections.singleton(sourceFile), Collections.emptyList(), stubsDir);
        assertEquals(2, mojo.stubCount);

        mojo.pluginArtifacts = Collections.emptyList();
        mojo.doStubGeneration(Collections.singleton(sourceFile), Collections.emptyList(), stubsDir);
        assertEquals(3, mojo.stubCount);
    }

    @Test
    public void skippedStubGenerationIsRetriedWhenToolchainHasNoJava() throws Exception {
        File output = tempFolder.newFolder("out");
        File source = tempFolder.newFile("Example.groovy");
        CountingStubMojo mojo = new CountingStubMojo();
        Build build = new Build();
        build.setDirectory(tempFolder.newFolder("target").getPath());
        doReturn(build).when(project).getBuild();
        mojo.project = project;
        mojo.useIncrementalCompilation = true;
        mojo.toolchainManager = mock(ToolchainManager.class);
        Toolchain toolchain = mock(Toolchain.class);
        doReturn(toolchain).when(mojo.toolchainManager).getToolchainFromBuildContext("jdk", mojo.session);
        mojo.supported = false;
        mojo.doStubGeneration(Collections.singleton(source), Collections.emptyList(), output);
        assertFalse(mojo.stubsGenerated);
        mojo.supported = true;
        mojo.doStubGeneration(Collections.singleton(source), Collections.emptyList(), output);
        mojo.doStubGeneration(Collections.singleton(source), Collections.emptyList(), output);
        assertEquals(2, mojo.stubCount);
        assertEquals(System.getProperty("java.home"), mojo.buildStubOptions("8", null).get("javaHome"));
        assertEquals(System.getProperty("java.version"), mojo.buildStubOptions("8", null).get("javaVersion"));
    }

    protected static class CountingStubMojo extends TestMojo {
        boolean supported = true;
        int stubCount = 0;
        String[] simulatedStubs = new String[0];

        @Override
        protected boolean performInProcessStubGeneration(GroovyStubConfiguration configuration, List<?> classpath) {
            stubCount++;
            if (!supported) {
                return false;
            }
            for (String stub : simulatedStubs) {
                File out = new File(configuration.getOutputDirectory(), stub);
                out.getParentFile().mkdirs();
                try {
                    Files.write(out.toPath(), "class Stub {}".getBytes(StandardCharsets.UTF_8));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
            return true;
        }
    }



    protected static class TestMojo extends AbstractGenerateStubsMojo {
        protected TestMojo() {
            this(GROOVY_1_8_2.toString(), false);
        }

        protected TestMojo(String groovyVersion) {
            this(groovyVersion, false);
        }

        protected TestMojo(String groovyVersion, boolean indy) {
            classWrangler = mock(ClassWrangler.class);
            doReturn(Version.parseFromString(groovyVersion)).when(classWrangler).getGroovyVersion();
            doReturn(indy).when(classWrangler).isGroovyIndy();
        }

        @Override
        public void execute() {
        }
    }

}
