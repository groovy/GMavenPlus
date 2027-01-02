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
    public void testInvalidStateCannotRemoveOutsideOutput() throws Exception {
        File output = new File(outputDirectory, "Example.class");
        Files.write(output.toPath(), new byte[]{1});
        tracker.recordRebuildSuccess(Collections.emptySet(), Collections.emptyList(), outputDirectory,
                Collections.emptySet(), Collections.emptyMap(), null, defaultOptions());
        File outside = new File(buildDirectory, "Example.class");
        Files.copy(output.toPath(), outside.toPath());
        File manifest = new File(tracker.getStatusDirectory(), "createdFiles.properties");
        String contents = new String(Files.readAllBytes(manifest.toPath()), StandardCharsets.UTF_8);
        Files.write(manifest.toPath(), contents.replace("Example.class", "../Example.class").getBytes(StandardCharsets.UTF_8));
        tracker.cleanPreviousOutputs(outputDirectory);
        assertTrue(outside.isFile());

        tracker.recordRebuildSuccess(Collections.emptySet(), Collections.emptyList(), outputDirectory,
                Collections.emptySet(), Collections.emptyMap(), null, defaultOptions());
        Files.write(manifest.toPath(), "bad=\\uZZZZ".getBytes(StandardCharsets.UTF_8));
        assertEquals("unreadable incremental build state", tracker.detectRebuildCause(Collections.emptySet(),
                Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, defaultOptions()));
        tracker.cleanPreviousOutputs(outputDirectory);
        assertTrue(output.isFile());
    }

    @Test
    public void testDetectsDependencyContentChangesWithPreservedTimestamp() throws Exception {
        File classes = tempFolder.newFolder("dependency");
        File services = new File(classes, "META-INF/services");
        File groovy = new File(classes, "META-INF/groovy");
        assertTrue(services.mkdirs());
        assertTrue(groovy.mkdirs());
        for (File dependency : Arrays.asList(tempFolder.newFile("lib.jar"), new File(classes, "Other.class"),
                new File(services, "org.codehaus.groovy.transform.ASTTransformation"),
                new File(groovy, "org.codehaus.groovy.runtime.ExtensionModule"))) {
            Files.write(dependency.toPath(), new byte[]{1});
            long modified = dependency.lastModified();
            List<File> classpath = Collections.singletonList(dependency.getName().endsWith(".jar") ? dependency : classes);
            String digest = tracker.computeClasspathDigest(classpath, outputDirectory, Collections.emptySet());
            assertTrue(dependency.setLastModified(100000L));
            assertEquals(digest, tracker.computeClasspathDigest(classpath, outputDirectory, Collections.emptySet()));
            Files.write(dependency.toPath(), new byte[]{2});
            assertTrue(dependency.setLastModified(modified));
            assertFalse(digest.equals(tracker.computeClasspathDigest(classpath, outputDirectory, Collections.emptySet())));
        }
    }

    @Test
    public void testFirstRunRequiresRebuildAndSecondRunIsUpToDate() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        Files.write(source.toPath(), "class Example {}".getBytes(StandardCharsets.UTF_8));
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        assertEquals("missing incremental build state",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        File generatedClass = new File(outputDirectory, "Example.class");
        Files.write(generatedClass.toPath(), new byte[]{1, 2, 3});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        assertNull(tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));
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
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));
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
                tracker.detectRebuildCause(expandedSources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));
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
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, updatedOptions));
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

        assertNull(tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, configScript, options));

        configScript.setLastModified(200_000L);
        assertEquals("changed configuration script",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, configScript, options));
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
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));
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

        assertNull(tracker.detectRebuildCause(sources, initialClasspath, outputDirectory, Collections.emptySet(), true, null, options));

        List<String> downgradedClasspath = Arrays.asList(outputDirectory.getAbsolutePath(), depJarV1.getAbsolutePath(), otherClassesDir.getAbsolutePath());
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, downgradedClasspath, outputDirectory, Collections.emptySet(), true, null, options));

        assertTrue(otherClass.delete());
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, initialClasspath, outputDirectory, Collections.emptySet(), true, null, options));
    }

    @Test
    public void testIgnoresConfiguredFuturePhaseClasspathDirectoryForStubGeneration() throws Exception {
        File stubsDir = tempFolder.newFolder("stubs");
        IncrementalBuildTracker stubTracker = new IncrementalBuildTracker(buildDirectory, "gmavenplus-plugin", "generateStubs", "default", stubsDir, log);
        File source = tempFolder.newFile("Example.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();
        List<String> classpath = Collections.singletonList(outputDirectory.getAbsolutePath());
        Set<File> ignoredDirs = Collections.singleton(outputDirectory);

        Map<String, IncrementalBuildTracker.FileFingerprint> before = stubTracker.prepareForRebuild(stubsDir);
        Files.write(new File(stubsDir, "Example.java").toPath(), "class Example {}".getBytes(StandardCharsets.UTF_8));
        stubTracker.recordRebuildSuccess(sources, classpath, stubsDir, ignoredDirs, before, null, options);

        Files.write(new File(outputDirectory, "CompiledLaterInBuild.class").toPath(), new byte[]{1, 2, 3});
        assertNull(stubTracker.detectRebuildCause(sources, classpath, stubsDir, ignoredDirs, false, null, options));
    }

    @Test
    public void testDetectsSameModuleJavaClassModifiedAddedOrDeletedBeforeSession() throws Exception {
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

        assertNull(tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options));

        Files.write(javaClass.toPath(), new byte[]{7, 8, 9});
        javaClass.setLastModified(build1Time + 500L);
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options));

        Files.write(javaClass.toPath(), new byte[]{9, 9});
        javaClass.setLastModified(build1Time);
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options));

        Files.write(javaClass.toPath(), new byte[]{7, 7});
        javaClass.setLastModified(build1Time);
        assertNull(tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options));

        File addedSibling = new File(outputDirectory, "AddedJavaSibling.class");
        Files.write(addedSibling.toPath(), new byte[]{1, 2});
        addedSibling.setLastModified(build1Time);
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options));
        assertTrue(addedSibling.delete());

        assertTrue(javaClass.delete());
        assertEquals("changed dependency",
                tracker.detectRebuildCause(sources, classpath, outputDirectory, Collections.emptySet(), true, null, options));
    }

    @Test
    public void testDetectsGeneratedOutputOverwrittenBeforeSessionStart() throws Exception {
        long build1Time = System.currentTimeMillis() - 10_000L;
        File source = tempFolder.newFile("GroovyType.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        File groovyClass = new File(outputDirectory, "GroovyType.class");
        Files.write(groovyClass.toPath(), "real-groovy-bytecode".getBytes(StandardCharsets.UTF_8));
        groovyClass.setLastModified(build1Time);
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        Files.write(groovyClass.toPath(), "stub-bytecode".getBytes(StandardCharsets.UTF_8));
        groovyClass.setLastModified(build1Time + 500L);
        assertEquals("modified generated output files",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));
    }

    @Test
    public void testScopesStateAndCleanupToOutputDirectory() throws Exception {
        File altOutputDirectory = new File(buildDirectory, "alt-classes");
        altOutputDirectory.mkdirs();
        File unrelatedClass = new File(altOutputDirectory, "SharedName.class");
        Files.write(unrelatedClass.toPath(), "unrelated".getBytes(StandardCharsets.UTF_8));

        File source = tempFolder.newFile("SharedName.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        IncrementalBuildTracker trackerA = new IncrementalBuildTracker(buildDirectory, "gmavenplus-plugin", "compile", "default", outputDirectory, log);
        Map<String, IncrementalBuildTracker.FileFingerprint> beforeA = trackerA.prepareForRebuild(outputDirectory);
        Files.write(new File(outputDirectory, "SharedName.class").toPath(), "groovy-a".getBytes(StandardCharsets.UTF_8));
        trackerA.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), beforeA, null, options);

        IncrementalBuildTracker trackerB = new IncrementalBuildTracker(buildDirectory, "gmavenplus-plugin", "compile", "default", altOutputDirectory, log);
        assertEquals("missing incremental build state",
                trackerB.detectRebuildCause(sources, Collections.emptyList(), altOutputDirectory, Collections.emptySet(), true, null, options));
        trackerB.prepareForRebuild(altOutputDirectory);
        assertTrue("Unrelated class in alternate output directory must not be deleted", unrelatedClass.isFile());

        tracker.cleanPreviousOutputs(altOutputDirectory);
        assertTrue("Shared-dir tracker must not delete files from a mismatched output directory", unrelatedClass.isFile());
    }

    @Test
    public void testPrepareForRebuildDeletesOnlyPreviouslyCreatedGroovyOutputsAndPreservesJavaOutputsAndUnrelatedEmptyDirs() throws Exception {
        File javaClass = new File(outputDirectory, "com/example/JavaOnly.class");
        javaClass.getParentFile().mkdirs();
        Files.write(javaClass.toPath(), new byte[]{9, 9, 9});
        javaClass.setLastModified(100_000L);
        File unrelatedEmptyDir = new File(outputDirectory, "resources/empty-dir");
        unrelatedEmptyDir.mkdirs();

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
        assertTrue("Unrelated empty resource directory must be preserved", unrelatedEmptyDir.isDirectory());
        assertFalse("Previously generated Groovy class A must be deleted", groovyClassA.exists());
        assertFalse("Previously generated Groovy class B must be deleted", groovyClassB.exists());
        assertFalse("Empty package directory from deleted Groovy class should be pruned", groovyClassB.getParentFile().exists());
        assertTrue(beforeSecondBuild.containsKey("com/example/JavaOnly.class"));
    }

    @Test
    public void testRecordRebuildSuccessClearsStateWhenBeforeSnapshotFailed() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        File javaClass = new File(outputDirectory, "JavaOnly.class");
        Files.write(javaClass.toPath(), new byte[]{1, 2});

        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), null, null, options);

        assertEquals("missing incremental build state",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));
        tracker.cleanPreviousOutputs(outputDirectory);
        assertTrue("Java class must not be deleted when snapshot failed", javaClass.isFile());
    }

    @Test
    public void testDetectsSourceModificationWithPreservedTimestampAndSameLength() throws Exception {
        File source = tempFolder.newFile("Example.groovy");
        Files.write(source.toPath(), "class Example { String v() { 'v1' } }".getBytes(StandardCharsets.UTF_8));
        source.setLastModified(100_000L);
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        Files.write(new File(outputDirectory, "Example.class").toPath(), new byte[]{1});
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        Files.write(source.toPath(), "class Example { String v() { 'v2' } }".getBytes(StandardCharsets.UTF_8));
        source.setLastModified(100_000L);
        assertEquals("changed source code",
                tracker.detectRebuildCause(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), true, null, options));
    }

    @Test
    public void testCleanPreviousOutputsPreservesFreshlyCompiledJavaClassReplacingGroovyClass() throws Exception {
        File source = tempFolder.newFile("Caller.groovy");
        Files.write(source.toPath(), "class Caller {}".getBytes(StandardCharsets.UTF_8));
        Set<File> sources = Collections.singleton(source);
        Map<String, String> options = defaultOptions();

        Map<String, IncrementalBuildTracker.FileFingerprint> before = tracker.prepareForRebuild(outputDirectory);
        File callerClass = new File(outputDirectory, "Caller.class");
        Files.write(callerClass.toPath(), "groovy-caller-bytecode".getBytes(StandardCharsets.UTF_8));
        tracker.recordRebuildSuccess(sources, Collections.emptyList(), outputDirectory, Collections.emptySet(), before, null, options);

        Files.write(callerClass.toPath(), "javac-caller-bytecode".getBytes(StandardCharsets.UTF_8));
        tracker.cleanPreviousOutputs(outputDirectory);

        assertTrue("Freshly compiled Java class at same path must not be deleted", callerClass.isFile());
        assertEquals("javac-caller-bytecode", new String(Files.readAllBytes(callerClass.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void testOutputDirectoryKeyResolvesExistingParentBeforeCreation() throws Exception {
        File existingParent = new File(buildDirectory, "mixedCase");
        assertTrue(existingParent.mkdirs());
        File configuredOutputBeforeCreate = new File(new File(buildDirectory, "MIXEDCASE"), "classes");
        File realOutputAfterCreate = new File(existingParent, "classes");

        IncrementalBuildTracker beforeCreateTracker = new IncrementalBuildTracker(
                buildDirectory, "gmavenplus-plugin", "compile", "default", configuredOutputBeforeCreate, log);
        assertTrue(realOutputAfterCreate.mkdirs());
        IncrementalBuildTracker afterCreateTracker = new IncrementalBuildTracker(
                buildDirectory, "gmavenplus-plugin", "compile", "default", realOutputAfterCreate, log);

        if (Files.exists(configuredOutputBeforeCreate.toPath())
                && configuredOutputBeforeCreate.toPath().toRealPath().equals(realOutputAfterCreate.toPath().toRealPath())) {
            assertEquals(beforeCreateTracker.getStatusDirectory(), afterCreateTracker.getStatusDirectory());
        }

        File symlinkParent = new File(buildDirectory, "symlinkParent");
        try {
            Files.createSymbolicLink(symlinkParent.toPath(), existingParent.toPath());
        } catch (UnsupportedOperationException | java.io.IOException e) {
            return;
        }
        String empty = tracker.computeClasspathDigest(Collections.emptyList(), outputDirectory, Collections.emptySet());
        assertEquals(empty, tracker.computeClasspathDigest(Collections.singletonList(symlinkParent),
                existingParent, Collections.emptySet()));
        assertEquals(empty, tracker.computeClasspathDigest(Collections.singletonList(existingParent),
                outputDirectory, Collections.singleton(symlinkParent)));

        File symlinkedOutputBeforeCreate = new File(symlinkParent, "nested-classes");
        File realNestedOutputAfterCreate = new File(existingParent, "nested-classes");
        IncrementalBuildTracker symlinkBeforeTracker = new IncrementalBuildTracker(
                buildDirectory, "gmavenplus-plugin", "compile", "default", symlinkedOutputBeforeCreate, log);
        assertTrue(realNestedOutputAfterCreate.mkdirs());
        IncrementalBuildTracker symlinkAfterTracker = new IncrementalBuildTracker(
                buildDirectory, "gmavenplus-plugin", "compile", "default", realNestedOutputAfterCreate, log);
        assertEquals(symlinkBeforeTracker.getStatusDirectory(), symlinkAfterTracker.getStatusDirectory());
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
