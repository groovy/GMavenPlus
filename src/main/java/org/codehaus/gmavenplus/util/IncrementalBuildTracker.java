package org.codehaus.gmavenplus.util;

import org.apache.maven.plugin.logging.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.CRC32;


/**
 * Tracks inputs, options, classpath digests, and generated outputs per Mojo execution to support
 * module-level incremental compilation and stub generation.
 *
 * <p>Works as defense in depth alongside {@code AbstractGenerateStubsMojo.resetStubModifiedDates}
 * ({@code 0L} stub timestamps, MGROOVY-187): {@code generateStubs} skips regenerating unchanged
 * stubs (leaving existing {@code 0L} stubs intact), {@code 0L} timestamps continue to protect
 * forked {@code generate-sources} lifecycles and {@code -Dmaven.compiler.useIncrementalCompilation=false}
 * builds, and this tracker detects when {@code javac} recompiles stubs into the output directory
 * during the current session so {@code gplus:compile} / {@code gplus:compileTests} overwrite them.
 */
public class IncrementalBuildTracker {

    protected static final String MAVEN_STATUS_ROOT = "maven-status";
    protected static final String INPUT_FILES_FILENAME = "inputFiles.properties";
    protected static final String CREATED_FILES_FILENAME = "createdFiles.lst";
    protected static final String SIBLING_CLASSES_FILENAME = "siblingClasses.lst";
    protected static final String METADATA_FILENAME = "metadata.properties";
    protected static final String OPTIONS_KEY_PREFIX = "option.";

    private final File statusDirectory;
    private final Log log;

    public IncrementalBuildTracker(File buildDirectory, String pluginArtifactId, String goal, String executionId, Log log) {
        if (buildDirectory != null && pluginArtifactId != null && goal != null && executionId != null) {
            this.statusDirectory = new File(new File(new File(new File(buildDirectory, MAVEN_STATUS_ROOT), pluginArtifactId), goal), executionId);
        } else {
            this.statusDirectory = null;
        }
        this.log = log;
    }

    public File getStatusDirectory() {
        return statusDirectory;
    }

    public String detectRebuildCause(
            Set<File> sources,
            List<?> classpath,
            File outputDirectory,
            Set<File> ignoredClasspathDirectories,
            boolean watchOutputDirectoryClasses,
            File configScript,
            Map<String, String> options,
            Long buildStartTimeMillis) {
        if (statusDirectory == null) {
            return "missing incremental build metadata";
        }
        File inputFilesFile = new File(statusDirectory, INPUT_FILES_FILENAME);
        File createdFilesFile = new File(statusDirectory, CREATED_FILES_FILENAME);
        File siblingClassesFile = new File(statusDirectory, SIBLING_CLASSES_FILENAME);
        File metadataFile = new File(statusDirectory, METADATA_FILENAME);
        if (!inputFilesFile.isFile() || !createdFilesFile.isFile() || !siblingClassesFile.isFile() || !metadataFile.isFile()) {
            return "missing incremental build state";
        }

        Map<String, Long> previousInputs;
        List<String> createdFiles;
        List<String> siblingClasses;
        Properties metadata;
        try {
            previousInputs = readTimestampMap(inputFilesFile);
            createdFiles = Files.readAllLines(createdFilesFile.toPath(), StandardCharsets.UTF_8);
            siblingClasses = Files.readAllLines(siblingClassesFile.toPath(), StandardCharsets.UTF_8);
            metadata = readProperties(metadataFile);
        } catch (IOException e) {
            if (log != null) {
                log.warn("Unable to read incremental build state from " + statusDirectory.getAbsolutePath() + "; forcing full rebuild.", e);
            }
            return "unreadable incremental build state";
        }

        Map<String, String> currentOptions = normalizeOptions(options);
        if (!Objects.equals(extractOptions(metadata), currentOptions)) {
            return "changed compiler configuration";
        }

        String previousConfigPath = metadata.getProperty("configScript.path");
        String currentConfigPath = configScript != null ? normalizePath(configScript) : null;
        if (!Objects.equals(previousConfigPath, currentConfigPath)) {
            return "changed configuration script";
        }
        if (configScript != null) {
            long currentConfigMtime = configScript.exists() ? getLastModifiedMillis(configScript) : -1L;
            long previousConfigMtime = parseLong(metadata.getProperty("configScript.lastModified"), Long.MIN_VALUE);
            if (currentConfigMtime != previousConfigMtime) {
                return "changed configuration script";
            }
        }

        Map<String, Long> currentInputs = collectSourceTimestamps(sources);
        if (!previousInputs.keySet().equals(currentInputs.keySet())) {
            return "added or removed source files";
        }
        for (Map.Entry<String, Long> entry : currentInputs.entrySet()) {
            Long previousTimestamp = previousInputs.get(entry.getKey());
            if (!Objects.equals(previousTimestamp, entry.getValue())) {
                return "changed source code";
            }
        }

        if (outputDirectory == null || !outputDirectory.exists()) {
            return "missing output directory";
        }
        for (String relativePath : createdFiles) {
            if (!relativePath.isEmpty() && !new File(outputDirectory, relativePath).isFile()) {
                return "missing generated output files";
            }
        }
        for (String relativePath : siblingClasses) {
            if (!relativePath.isEmpty() && !new File(outputDirectory, relativePath).isFile()) {
                return "changed dependency";
            }
        }

        long previousBuildTimestamp = parseLong(metadata.getProperty("buildTimestamp"), -1L);
        if (watchOutputDirectoryClasses && hasOutputDirectoryModifiedInCurrentSession(outputDirectory, previousBuildTimestamp, buildStartTimeMillis)) {
            return "changed dependency";
        }

        String previousClasspathDigest = metadata.getProperty("classpathDigest", "");
        String currentClasspathDigest = computeClasspathDigest(classpath, outputDirectory, ignoredClasspathDirectories);
        if (!Objects.equals(previousClasspathDigest, currentClasspathDigest)) {
            return "changed dependency";
        }

        return null;
    }

    public void cleanPreviousOutputs(File outputDirectory) {
        if (statusDirectory == null) {
            return;
        }
        if (outputDirectory != null) {
            File createdFilesFile = new File(statusDirectory, CREATED_FILES_FILENAME);
            if (createdFilesFile.isFile()) {
                try {
                    List<String> previousOutputs = Files.readAllLines(createdFilesFile.toPath(), StandardCharsets.UTF_8);
                    for (String relativePath : previousOutputs) {
                        if (!relativePath.isEmpty()) {
                            File oldFile = new File(outputDirectory, relativePath);
                            if (oldFile.isFile() && !oldFile.delete() && log != null) {
                                log.warn("Unable to delete stale output file " + oldFile.getAbsolutePath() + ".");
                            }
                        }
                    }
                    pruneEmptyDirectories(outputDirectory, outputDirectory);
                } catch (IOException e) {
                    if (log != null) {
                        log.warn("Unable to clean previous output files listed in " + createdFilesFile.getAbsolutePath() + ".", e);
                    }
                }
            }
        }
        clearState();
    }

    public Map<String, FileFingerprint> prepareForRebuild(File outputDirectory) {
        cleanPreviousOutputs(outputDirectory);
        return snapshotOutputDirectory(outputDirectory);
    }

    public void recordRebuildSuccess(
            Set<File> sources,
            List<?> classpath,
            File outputDirectory,
            Set<File> ignoredClasspathDirectories,
            Map<String, FileFingerprint> filesBeforeBuild,
            File configScript,
            Map<String, String> options) {
        if (statusDirectory == null) {
            return;
        }
        if (!statusDirectory.exists() && !statusDirectory.mkdirs() && log != null) {
            log.warn("Unable to create incremental build status directory " + statusDirectory.getAbsolutePath() + ".");
            return;
        }

        Map<String, FileFingerprint> currentOutputs = snapshotOutputDirectory(outputDirectory);
        Set<String> createdFiles = new TreeSet<>();
        Set<String> siblingClasses = new TreeSet<>();
        long maxOutputTimestamp = System.currentTimeMillis();
        for (Map.Entry<String, FileFingerprint> entry : currentOutputs.entrySet()) {
            String relativePath = entry.getKey();
            FileFingerprint currentFingerprint = entry.getValue();
            if (currentFingerprint.lastModified > maxOutputTimestamp) {
                maxOutputTimestamp = currentFingerprint.lastModified;
            }
            FileFingerprint beforeFingerprint = filesBeforeBuild != null ? filesBeforeBuild.get(relativePath) : null;
            if (beforeFingerprint == null || !beforeFingerprint.equals(currentFingerprint)) {
                createdFiles.add(relativePath);
            } else if (isClassFile(relativePath)) {
                siblingClasses.add(relativePath);
            }
        }

        Properties inputProps = new Properties();
        for (Map.Entry<String, Long> entry : collectSourceTimestamps(sources).entrySet()) {
            inputProps.setProperty(entry.getKey(), Long.toString(entry.getValue()));
        }

        Properties metadata = new Properties();
        metadata.setProperty("buildTimestamp", Long.toString(maxOutputTimestamp));
        metadata.setProperty("classpathDigest", computeClasspathDigest(classpath, outputDirectory, ignoredClasspathDirectories));
        if (configScript != null) {
            metadata.setProperty("configScript.path", normalizePath(configScript));
            metadata.setProperty("configScript.lastModified", Long.toString(configScript.exists() ? getLastModifiedMillis(configScript) : -1L));
        }
        for (Map.Entry<String, String> entry : normalizeOptions(options).entrySet()) {
            metadata.setProperty(OPTIONS_KEY_PREFIX + entry.getKey(), entry.getValue());
        }

        try {
            writeProperties(new File(statusDirectory, INPUT_FILES_FILENAME), inputProps);
            Files.write(new File(statusDirectory, CREATED_FILES_FILENAME).toPath(), createdFiles, StandardCharsets.UTF_8);
            Files.write(new File(statusDirectory, SIBLING_CLASSES_FILENAME).toPath(), siblingClasses, StandardCharsets.UTF_8);
            writeProperties(new File(statusDirectory, METADATA_FILENAME), metadata);
        } catch (IOException e) {
            if (log != null) {
                log.warn("Unable to write incremental build state to " + statusDirectory.getAbsolutePath() + ".", e);
            }
        }
    }

    public void clearState() {
        if (statusDirectory != null && statusDirectory.isDirectory()) {
            List<File> filesToDelete = new ArrayList<>();
            filesToDelete.add(new File(statusDirectory, INPUT_FILES_FILENAME));
            filesToDelete.add(new File(statusDirectory, CREATED_FILES_FILENAME));
            filesToDelete.add(new File(statusDirectory, SIBLING_CLASSES_FILENAME));
            filesToDelete.add(new File(statusDirectory, METADATA_FILENAME));
            for (File file : filesToDelete) {
                if (file.isFile() && !file.delete() && log != null) {
                    log.warn("Unable to delete incremental build status file " + file.getAbsolutePath() + ".");
                }
            }
        }
    }

    protected boolean hasOutputDirectoryModifiedInCurrentSession(File outputDirectory, long previousBuildTimestamp, Long buildStartTimeMillis) {
        if (outputDirectory == null || !outputDirectory.isDirectory() || buildStartTimeMillis == null || previousBuildTimestamp < 0L) {
            return false;
        }
        // Filesystems with 1s timestamp granularity can floor mtimes slightly below session startTime.
        final long effectiveSessionStart = buildStartTimeMillis >= previousBuildTimestamp + 1000L
                ? (buildStartTimeMillis / 1000L) * 1000L
                : Math.max(previousBuildTimestamp + 1L, buildStartTimeMillis - 50L);
        final boolean[] modified = new boolean[]{false};
        try {
            Files.walkFileTree(outputDirectory.toPath(), new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isRegularFile() && isClassFile(file.getFileName().toString())
                            && attrs.lastModifiedTime().toMillis() >= effectiveSessionStart) {
                        modified[0] = true;
                        return FileVisitResult.TERMINATE;
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            if (log != null) {
                log.warn("Unable to inspect output directory " + outputDirectory.getAbsolutePath() + " for class updates.", e);
            }
            return true;
        }
        return modified[0];
    }

    protected String computeClasspathDigest(List<?> classpath, File outputDirectory, Set<File> ignoredClasspathDirectories) {
        MessageDigest digest = newSha256();
        if (classpath == null || classpath.isEmpty()) {
            return toHex(digest.digest());
        }
        Set<Path> excludedPaths = new HashSet<>();
        if (outputDirectory != null) {
            excludedPaths.add(outputDirectory.toPath().toAbsolutePath().normalize());
        }
        if (ignoredClasspathDirectories != null) {
            for (File ignored : ignoredClasspathDirectories) {
                if (ignored != null) {
                    excludedPaths.add(ignored.toPath().toAbsolutePath().normalize());
                }
            }
        }

        for (Object element : classpath) {
            if (element == null) {
                continue;
            }
            File classpathFile = element instanceof File ? (File) element : new File(element.toString());
            Path normalizedPath = classpathFile.toPath().toAbsolutePath().normalize();
            if (excludedPaths.contains(normalizedPath)) {
                continue;
            }
            updateDigest(digest, "ENTRY:" + normalizedPath + "\n");
            if (classpathFile.isDirectory()) {
                updateDigestForClasspathDirectory(digest, normalizedPath);
            } else if (classpathFile.isFile()) {
                updateDigest(digest, "FILE:" + classpathFile.length() + ":" + getLastModifiedMillis(classpathFile) + "\n");
            } else {
                updateDigest(digest, "MISSING\n");
            }
        }
        return toHex(digest.digest());
    }

    private void updateDigestForClasspathDirectory(MessageDigest digest, final Path directory) {
        updateDigest(digest, "DIR\n");
        final Map<String, String> entries = new TreeMap<>();
        try {
            Files.walkFileTree(directory, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isRegularFile()) {
                        String fileName = file.getFileName().toString();
                        if (isClassFile(fileName) || isArchiveFile(fileName)) {
                            String relative = directory.relativize(file).toString().replace('\\', '/');
                            entries.put(relative, attrs.size() + ":" + attrs.lastModifiedTime().toMillis());
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            if (log != null) {
                log.warn("Unable to inspect classpath directory " + directory + " for changes.", e);
            }
            updateDigest(digest, "ERROR:" + System.nanoTime() + "\n");
            return;
        }
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            updateDigest(digest, entry.getKey() + "=" + entry.getValue() + "\n");
        }
    }

    protected static Map<String, FileFingerprint> snapshotOutputDirectory(File outputDirectory) {
        if (outputDirectory == null || !outputDirectory.isDirectory()) {
            return Collections.emptyMap();
        }
        final Map<String, FileFingerprint> snapshot = new TreeMap<>();
        final Path root = outputDirectory.toPath();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (attrs.isRegularFile()) {
                        String relative = root.relativize(file).toString().replace('\\', '/');
                        snapshot.put(relative, new FileFingerprint(
                                attrs.lastModifiedTime().toMillis(),
                                attrs.size(),
                                computeCrc32(file)));
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            return Collections.emptyMap();
        }
        return snapshot;
    }

    private static long computeCrc32(Path file) throws IOException {
        CRC32 crc = new CRC32();
        byte[] buffer = new byte[8192];
        try (InputStream in = Files.newInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                crc.update(buffer, 0, read);
            }
        }
        return crc.getValue();
    }

    private static boolean isClassFile(String fileName) {
        return fileName.toLowerCase(Locale.ROOT).endsWith(".class");
    }

    private static boolean isArchiveFile(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jar") || lower.endsWith(".zip");
    }

    private static void pruneEmptyDirectories(File rootDirectory, File currentDirectory) {
        if (currentDirectory == null || !currentDirectory.isDirectory()) {
            return;
        }
        File[] children = currentDirectory.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    pruneEmptyDirectories(rootDirectory, child);
                }
            }
        }
        if (!currentDirectory.equals(rootDirectory)) {
            File[] remaining = currentDirectory.listFiles();
            if (remaining != null && remaining.length == 0) {
                currentDirectory.delete();
            }
        }
    }

    private static Map<String, Long> collectSourceTimestamps(Set<File> sources) {
        if (sources == null || sources.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Long> timestamps = new TreeMap<>();
        for (File source : sources) {
            if (source != null) {
                timestamps.put(normalizePath(source), getLastModifiedMillis(source));
            }
        }
        return timestamps;
    }

    private static long getLastModifiedMillis(File file) {
        try {
            return Files.getLastModifiedTime(file.toPath()).toMillis();
        } catch (IOException e) {
            return file.lastModified();
        }
    }

    private static String normalizePath(File file) {
        return file.toPath().toAbsolutePath().normalize().toString();
    }

    private static Map<String, String> normalizeOptions(Map<String, String> options) {
        if (options == null || options.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : options.entrySet()) {
            if (entry.getKey() != null) {
                normalized.put(entry.getKey(), entry.getValue() != null ? entry.getValue() : "");
            }
        }
        return normalized;
    }

    private static Map<String, String> extractOptions(Properties metadata) {
        Map<String, String> extracted = new HashMap<>();
        for (String name : metadata.stringPropertyNames()) {
            if (name.startsWith(OPTIONS_KEY_PREFIX)) {
                extracted.put(name.substring(OPTIONS_KEY_PREFIX.length()), metadata.getProperty(name, ""));
            }
        }
        return extracted;
    }

    private static Map<String, Long> readTimestampMap(File file) throws IOException {
        Properties props = readProperties(file);
        Map<String, Long> map = new HashMap<>();
        for (String key : props.stringPropertyNames()) {
            map.put(key, parseLong(props.getProperty(key), -1L));
        }
        return map;
    }

    private static Properties readProperties(File file) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file.toPath())) {
            props.load(in);
        }
        return props;
    }

    private static void writeProperties(File file, Properties props) throws IOException {
        try (OutputStream out = Files.newOutputStream(file.toPath())) {
            props.store(out, null);
        }
    }

    private static long parseLong(String value, long defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 MessageDigest not available", e);
        }
    }

    private static void updateDigest(MessageDigest digest, String value) {
        digest.update(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    public static final class FileFingerprint {
        private final long lastModified;
        private final long size;
        private final long crc32;

        public FileFingerprint(long lastModified, long size, long crc32) {
            this.lastModified = lastModified;
            this.size = size;
            this.crc32 = crc32;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof FileFingerprint)) {
                return false;
            }
            FileFingerprint that = (FileFingerprint) o;
            return lastModified == that.lastModified && size == that.size && crc32 == that.crc32;
        }

        @Override
        public int hashCode() {
            return Objects.hash(lastModified, size, crc32);
        }
    }

}
