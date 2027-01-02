package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.model.Build;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugin.descriptor.MojoDescriptor;
import org.apache.maven.plugin.descriptor.PluginDescriptor;
import org.apache.maven.project.MavenProject;
import org.apache.maven.toolchain.Toolchain;
import org.apache.maven.toolchain.ToolchainManager;
import org.codehaus.gmavenplus.model.GroovyCompileConfiguration;
import org.codehaus.gmavenplus.model.IncludeClasspath;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockitoAnnotations;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for the AbstractCompileMojo class.
 *
 * @author Keegan Witt
 */
public class AbstractCompileMojoTest {
    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private TestMojo testMojo;

    @Before
    public void setup() {
        MockitoAnnotations.openMocks(this);
        testMojo = new TestMojo();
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
    public void testIncrementalCompilationSkipsUpToDateAndCleansStaleClassesOnRebuild() throws Exception {
        File buildDir = tempFolder.newFolder("target");
        File classesDir = new File(buildDir, "classes");
        classesDir.mkdirs();
        File sourceFile = tempFolder.newFile("Widget.groovy");
        sourceFile.setLastModified(100_000L);

        CountingCompileMojo mojo = createConfiguredCompileMojo(buildDir);
        mojo.useIncrementalCompilation = true;
        mojo.simulatedOutputs = new String[]{"OldName.class"};
        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(1, mojo.compileCount);
        assertTrue(new File(classesDir, "OldName.class").isFile());

        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(1, mojo.compileCount);

        sourceFile.setLastModified(200_000L);
        mojo.simulatedOutputs = new String[]{"NewName.class"};
        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(2, mojo.compileCount);
        assertFalse(new File(classesDir, "OldName.class").exists());
        assertTrue(new File(classesDir, "NewName.class").isFile());

        mojo.doCompile(Collections.emptySet(), Collections.emptyList(), classesDir);
        assertFalse(new File(classesDir, "NewName.class").exists());
    }

    @Test
    public void testIncrementalCompilationDisabledByDefaultAlwaysCompiles() throws Exception {
        File buildDir = tempFolder.newFolder("target-no-inc");
        File classesDir = new File(buildDir, "classes");
        classesDir.mkdirs();
        File sourceFile = tempFolder.newFile("Always.groovy");

        CountingCompileMojo mojo = createConfiguredCompileMojo(buildDir);
        assertFalse(mojo.useIncrementalCompilation);
        mojo.simulatedOutputs = new String[]{"Always.class"};

        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(2, mojo.compileCount);
    }

    @Test
    public void testIncrementalCompilationTracksPluginClasspathForProjectAndPluginMode() throws Exception {
        File buildDir = tempFolder.newFolder("target-plugin-cp");
        File classesDir = new File(buildDir, "classes");
        classesDir.mkdirs();
        File sourceFile = tempFolder.newFile("PluginDep.groovy");
        File groovyJar = tempFolder.newFile("groovy-4.0.31.jar");
        Files.write(groovyJar.toPath(), "jar".getBytes(StandardCharsets.UTF_8));
        Artifact groovyArtifact = mock(Artifact.class);
        doReturn(groovyJar).when(groovyArtifact).getFile();

        CountingCompileMojo mojo = createConfiguredCompileMojo(buildDir);
        mojo.useIncrementalCompilation = true;
        mojo.includeClasspath = IncludeClasspath.PROJECT_AND_PLUGIN;
        mojo.pluginArtifacts = Collections.singletonList(groovyArtifact);
        mojo.simulatedOutputs = new String[]{"PluginDep.class"};

        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(1, mojo.compileCount);

        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(1, mojo.compileCount);

        mojo.pluginArtifacts = Collections.emptyList();
        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(2, mojo.compileCount);
    }

    @Test
    public void testIncrementalCompilationTracksOnlyPluginClasspathForPluginOnlyMode() throws Exception {
        File buildDir = tempFolder.newFolder("target-plugin-only");
        File classesDir = new File(buildDir, "classes");
        classesDir.mkdirs();
        File sourceFile = tempFolder.newFile("PluginOnly.groovy");
        File groovyJar = tempFolder.newFile("groovy-plugin.jar");
        File projectJar = tempFolder.newFile("project-dep.jar");
        Files.write(groovyJar.toPath(), "jar".getBytes(StandardCharsets.UTF_8));
        Files.write(projectJar.toPath(), "proj".getBytes(StandardCharsets.UTF_8));
        Artifact groovyArtifact = mock(Artifact.class);
        doReturn(groovyJar).when(groovyArtifact).getFile();

        CountingCompileMojo mojo = createConfiguredCompileMojo(buildDir);
        mojo.useIncrementalCompilation = true;
        mojo.includeClasspath = IncludeClasspath.PLUGIN_ONLY;
        mojo.pluginArtifacts = Collections.singletonList(groovyArtifact);
        mojo.simulatedOutputs = new String[]{"PluginOnly.class"};

        mojo.doCompile(Collections.singleton(sourceFile), Collections.singletonList(projectJar.getAbsolutePath()), classesDir);
        assertEquals(1, mojo.compileCount);

        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(1, mojo.compileCount);

        mojo.pluginArtifacts = Collections.emptyList();
        mojo.doCompile(Collections.singleton(sourceFile), Collections.emptyList(), classesDir);
        assertEquals(2, mojo.compileCount);
    }

    private CountingCompileMojo createConfiguredCompileMojo(File buildDir) {
        CountingCompileMojo mojo = new CountingCompileMojo();
        MavenProject project = mock(MavenProject.class);
        Build build = mock(Build.class);
        doReturn(buildDir.getAbsolutePath()).when(build).getDirectory();
        doReturn(build).when(project).getBuild();
        mojo.project = project;

        PluginDescriptor pluginDescriptor = new PluginDescriptor();
        pluginDescriptor.setArtifactId("gmavenplus-plugin");
        MojoDescriptor mojoDescriptor = new MojoDescriptor();
        mojoDescriptor.setGoal("compile");
        mojoDescriptor.setPluginDescriptor(pluginDescriptor);
        mojo.pluginDescriptor = pluginDescriptor;
        mojo.mojoExecution = new MojoExecution(mojoDescriptor, "default");
        return mojo;
    }

    @Test
    public void skippedCompilationIsRetriedWhenToolchainHasNoJava() throws Exception {
        File output = tempFolder.newFolder("out");
        File source = tempFolder.newFile("Example.groovy");
        CountingCompileMojo mojo = createConfiguredCompileMojo(tempFolder.newFolder("target"));
        mojo.useIncrementalCompilation = true;
        mojo.toolchainManager = mock(ToolchainManager.class);
        Toolchain toolchain = mock(Toolchain.class);
        doReturn(toolchain).when(mojo.toolchainManager).getToolchainFromBuildContext("jdk", mojo.session);
        mojo.supported = false;
        mojo.doCompile(Collections.singleton(source), Collections.emptyList(), output);
        mojo.supported = true;
        mojo.doCompile(Collections.singleton(source), Collections.emptyList(), output);
        mojo.doCompile(Collections.singleton(source), Collections.emptyList(), output);
        assertEquals(2, mojo.compileCount);
        assertEquals(System.getProperty("java.home"), mojo.buildCompileOptions("8", null).get("javaHome"));
        assertEquals(System.getProperty("java.version"), mojo.buildCompileOptions("8", null).get("javaVersion"));
    }

    protected static class CountingCompileMojo extends TestMojo {
        boolean supported = true;
        int compileCount = 0;
        String[] simulatedOutputs = new String[0];

        @Override
        protected boolean performInProcessCompilation(GroovyCompileConfiguration configuration, List<?> classpath) {
            compileCount++;
            if (!supported) {
                return false;
            }
            for (String output : simulatedOutputs) {
                File out = new File(configuration.getCompileOutputDirectory(), output);
                out.getParentFile().mkdirs();
                try {
                    Files.write(out.toPath(), "bytecode".getBytes(StandardCharsets.UTF_8));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
            return true;
        }
    }

    protected static class TestMojo extends AbstractCompileMojo {
        protected TestMojo() {
            this(GROOVY_1_5_0.toString(), false);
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
