package org.codehaus.gmavenplus.util;

import org.apache.maven.plugin.logging.Log;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;


public class IncrementalBuildTrackerTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Mock
    private Log log;

    private File buildDirectory;
    private File outputDirectory;
    private IncrementalBuildTracker tracker;

    @Before
    public void setup() throws Exception {
        MockitoAnnotations.openMocks(this);
        buildDirectory = tempFolder.newFolder("target");
        outputDirectory = new File(buildDirectory, "classes");
        outputDirectory.mkdirs();
        tracker = new IncrementalBuildTracker(buildDirectory, "gmavenplus-plugin", "compile", "default", log);
    }

    @Test
    public void testFirstRunRequiresRebuildAndSecondRunIsUpToDate() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        Files.write(source.toPath(), "class Example {}".getBytes(StandardCharsets.UTF_8));
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        assertEquals("missing incremental build state",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options, null));

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        File generatedClass = new File(outputDirectory, "Example.class");
        Files.write(generatedClass.toPath(), new byte[]{1, 2, 3});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        assertNull(tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options, null));
    }

    @Test
    public void testDetectsSourceModification() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        source.setLastModified(100_000L);
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        Files.write(new File(outputDirectory, "Example.class").toPath(), new byte[]{1});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        source.setLastModified(200_000L);
        assertEquals("changed source code",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options, null));
    }

    @Test
    public void testDetectsAddedOrRemovedSources() throws Exception {
        File source1 = tempFolder.newFile("First.groovy");
        File source2 = tempFolder.newFile("Second.groovy");
        Set<File> initialSources = Collections.singleton(source1);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        Files.write(new File(outputDirectory, "First.class").toPath(), new byte[]{1});
        tracker.recordRebuildSuccess(initialSources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        Set<File> expandedSources = new LinkedHashSet<>(Arrays.asList(source1, source2));
        assertEquals("added or removed source files",
                tracker.detectRebuildCause(expandedSources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options, null));
    }

    @Test
    public void testDetectsCompilerOptionChange() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        Files.write(new File(outputDirectory, "Example.class").toPath(), new byte[]{1});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        Map<String, String> updatedOptions = defaultOptions();
        updatedOptions.put("targetBytecode", "21");
        assertEquals("changed compiler configuration",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, updatedOptions, null));
    }

    @Test
    public void testDetectsConfigScriptChange() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        File configScript = tempFolder.newFile("config.groovy");
        configScript.setLastModified(100_000L);
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        Files.write(new File(outputDirectory, "Example.class").toPath(), new byte[]{1});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, configScript, options);

        assertNull(tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, configScript, options, null));

        configScript.setLastModified(200_000L);
        assertEquals("changed configuration script",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, configScript, options, null));
    }

    @Test
    public void testDetectsMissingGeneratedOutputFiles() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        File generatedClass = new File(outputDirectory, "Example.class");
        Files.write(generatedClass.toPath(), new byte[]{1});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        assertTrue(generatedClass.delete());
        assertEquals("missing generated output files",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options, null));
    }

    @Test
    public void testDetectsClasspathJarVersionSwapEvenToOlderCachedJarAndDirectoryChanges() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        File depJarV2 = tempFolder.newFile("dep-2.0.jar");
        File depJarV1 = tempFolder.newFile("dep-1.0.jar");
        File otherClassesDir = tempFolder.newFolder("other-classes");
        File otherClass = new File(otherClassesDir, "Other.class");
        Files.write(depJarV2.toPath(), new byte[]{2, 2});
        Files.write(depJarV1.toPath(), new byte[]{1});
        Files.write(otherClass.toPath(), new byte[]{1});

        long now = System.currentTimeMillis();
        depJarV2.setLastModified(now - 10_000L);
        depJarV1.setLastModified(now - 900_000L);
        otherClass.setLastModified(now - 10_000L);

        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();
        List<String> initialClasspath = Arrays.asList(outputDirectory.getAbsolutePath(), depJarV2.getAbsolutePath(), otherClassesDir.getAbsolutePath());

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        File ownClass = new File(outputDirectory, "Example.class");
        Files.write(ownClass.toPath(), new byte[]{1});
        ownClass.setLastModified(now);
        tracker.recordRebuildSuccess(sources, initialClasspath, outputDirectory, Collections.emptySet(), before, null, options);

        assertNull(tracker.detectRebuildCause(sources, initialClasspath, outputDirectory, Collections.emptySet(), true, null, options, now + 5_000L));

        List<String> downgradedClasspath = Arrays.asList(outputDirectory.getAbsolutePath(), depJarV1.getAbsolutePath(), otherClassesDir.getAbsolutePath());
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, downgradedClasspath, outputDirectory, Collections.emptySet(), true, null, options, now + 5_000L));

        assertTrue(otherClass.delete());
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, initialClasspath, outputDirectory, Collections.emptySet(), true, null, options, now + 5_000L));
    }

    @Test
    public void testIgnoresConfiguredFuturePhaseClasspathDirectoryForStubGeneration() throws Exception {
        File stubsDir = tempFolder.newFolder("stubs");
        IncrementalBuildTracker stubTracker = new IncrementalBuildTracker(buildDirectory, "gmavenplus-plugin", "generateStubs", "default", log);
        File source = tempFolder.newFile("Example.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();
        List<String> classpath = Collections.singletonList(outputDirectory.getAbsolutePath());
        Set<File> ignoredDirs = Collections.singleton(outputDirectory);

        Map<String, IncrementalBuildTracker.FileFingerprint> before = stubTracker.prepareForRebuild(stubsDir);
        Files.write(new File(stubsDir, "Example.java").toPath(), "class Example {}".getBytes(StandardCharsets.UTF_8));
        stubTracker.recordRebuildSuccess(sources, classpath, stubsDir, ignoredDirs, before, null, options);

        Files.write(new File(outputDirectory, "CompiledLaterInBuild.class").toPath(), new byte[]{1, 2, 3});
        assertNull(stubTracker.detectRebuildCause(sources, classpath, stubsDir, ignoredDirs, false, null, options, System.currentTimeMillis() + 5_000L));
    }

    @Test
    public void testDetectsSameModuleJavaClassModifiedInCurrentSessionOrDeleted() throws Exception {
        long build1Time = System.currentTimeMillis() - 10_000L;
        File javaClass = new File(outputDirectory, "JavaSibling.class");
        Files.write(javaClass.toPath(), new byte[]{7, 7});
        javaClass.setLastModified(build1Time);

        File source = tempFolder.newFile("GroovyCaller.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();
        List<String> classpath = Collections.singletonList(outputDirectory.getAbsolutePath());

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        File groovyClass = new File(outputDirectory, "GroovyCaller.class");
        Files.write(groovyClass.toPath(), new byte[]{8, 8});
        groovyClass.setLastModified(build1Time);
        tracker.recordRebuildSuccess(sources, classpath, outputDirectory, Collections.emptySet(), before, null, options);

        long session2Start = System.currentTimeMillis() + 5_000L;
        assertNull(tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options, session2Start));

        javaClass.setLastModified(session2Start + 100L);
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options, session2Start));

        javaClass.setLastModified(build1Time);
        assertNull(tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options, session2Start));

        assertTrue(javaClass.delete());
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options, session2Start));
    }

    @Test
    public void testPrepareForRebuildDeletesOnlyPreviouslyCreatedGroovyOutputsAndPreservesJavaOutputs() throws Exception {
        File javaClass = new File(outputDirectory, "com/example/JavaOnly.class");
        javaClass.getParentFile().mkdirs();
        Files.write(javaClass.toPath(), new byte[]{9, 9, 9});
        javaClass.setLastModified(100_000L);

        File source = tempFolder.newFile("GroovyTypes.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> beforeFirstBuild = tracker.prepareForRebuild(outputDirectory);
        File groovyClassA = new File(outputDirectory, "com/example/Alpha.class");
        File groovyClassB = new File(outputDirectory, "com/example/oldpkg/Beta.class");
        groovyClassB.getParentFile().mkdirs();
        Files.write(groovyClassA.toPath(), new byte[]{1});
        Files.write(groovyClassB.toPath(), new byte[]{2});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), beforeFirstBuild, null, options);

        assertNotNull(tracker.getStatusDirectory());
        Map<String, IncrementalBuildTracker.FileFingerprint> beforeSecondBuild = tracker.prepareForRebuild(outputDirectory);

        assertTrue("Java-compiled class must be preserved", javaClass.isFile());
        assertFalse("Previously generated Groovy class A must be deleted", groovyClassA.exists());
        assertFalse("Previously generated Groovy class B must be deleted", groovyClassB.exists());
        assertFalse("Empty package directory from deleted Groovy class should be pruned", groovyClassB.getParentFile().exists());
        assertTrue(beforeSecondBuild.containsKey("com/example/JavaOnly.class"));
    }

    @Test
    public void testDetectsOverwrittenStubClassEvenWithIdenticalTimestamp() throws Exception {
        File jointClass = new File(outputDirectory, "Joint.class");
        Files.write(jointClass.toPath(), "stub-bytecode".getBytes(StandardCharsets.UTF_8));
        jointClass.setLastModified(100_000L);

        File source = tempFolder.newFile("Joint.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        Files.write(jointClass.toPath(), "groovy-compiled-bytecode".getBytes(StandardCharsets.UTF_8));
        jointClass.setLastModified(100_000L);
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        tracker.prepareForRebuild(outputDirectory);
        assertFalse("Overwritten stub class should be tracked even when timestamp ticks match", jointClass.exists());
    }

    private static Map<String, String> defaultOptions() {
        Map<String, String> options = new LinkedHashMap<>();
        options.put("targetBytecode", "17");
        options.put("parameters", "false");
        return options;
    }

}
