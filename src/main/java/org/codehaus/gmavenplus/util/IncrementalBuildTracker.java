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
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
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
import java.util.zip.CRC32;


/**
 * Tracks inputs, options, classpath digests, and generated outputs per Mojo execution to support
 * module-level incremental compilation, stub generation, and GroovyDoc.
 *
 * <p>Works as defense in depth alongside {@code AbstractGenerateStubsMojo.resetStubModifiedDates}
 * ({@code 0L} stub timestamps, MGROOVY-187): when enabled, {@code generateStubs} skips regenerating
 * unchanged stubs (leaving existing {@code 0L} stubs intact), {@code 0L} timestamps continue to protect
 * forked {@code generate-sources} lifecycles and non-incremental builds, and this tracker detects when
 * {@code javac} recompiles stubs or updates sibling classes in the output directory so
 * {@code gplus:compile} / {@code gplus:compileTests} overwrite them.
 */
public class IncrementalBuildTracker {

    protected static final String MAVEN_STATUS_ROOT = "maven-status";
    protected static final String INPUT_FILES_FILENAME = "inputFiles.properties";
    protected static final String CREATED_FILES_FILENAME = "createdFiles.properties";
    protected static final String SIBLING_CLASSES_FILENAME = "siblingClasses.properties";
    protected static final String METADATA_FILENAME = "metadata.properties";
    protected static final String OPTIONS_KEY_PREFIX = "option.";

    private final File statusDirectory;
    private final Log log;
    private final boolean includeResources;

    public IncrementalBuildTracker(File buildDirectory, String pluginArtifactId, String goal, String executionId, Log log) {
        this(buildDirectory, pluginArtifactId, goal, executionId, null, log);
    }

    public IncrementalBuildTracker(File buildDirectory, String pluginArtifactId, String goal, String executionId, File outputDirectory, Log log) {
        this(buildDirectory, pluginArtifactId, goal, executionId, outputDirectory, log, false);
    }

    public IncrementalBuildTracker(File buildDirectory, String pluginArtifactId, String goal, String executionId,
                                   File outputDirectory, Log log, boolean includeResources) {
        this.includeResources = includeResources;
        if (buildDirectory != null && pluginArtifactId != null && goal != null && executionId != null) {
            File executionStatusDir = new File(new File(new File(new File(buildDirectory, MAVEN_STATUS_ROOT), pluginArtifactId), goal), executionId);
            this.statusDirectory = outputDirectory != null
                    ? new File(executionStatusDir, shortHash(normalizePath(outputDirectory)))
                    : executionStatusDir;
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
            Map<String, String> options) {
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

        Map<String, String> previousInputs;
        Map<String, String> createdFiles;
        Map<String, String> siblingClasses;
        Properties metadata;
        try {
            previousInputs = readStringMap(inputFilesFile);
            createdFiles = readStringMap(createdFilesFile);
            siblingClasses = readStringMap(siblingClassesFile);
            metadata = readProperties(metadataFile);
        } catch (IOException e) {
            if (log != null) {
                log.warn("Unable to read incremental build state from " + statusDirectory.getAbsolutePath() + "; forcing full rebuild.", e);
            }
            return "unreadable incremental build state";
        }

        if (outputDirectory == null) {
            return "missing output directory";
        }
        if (!Objects.equals(metadata.getProperty("outputDirectory"), normalizePath(outputDirectory))) {
            return "changed output directory";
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
            String currentConfigFingerprint = computeFileFingerprintString(configScript);
            String previousConfigFingerprint = metadata.getProperty("configScript.fingerprint");
            if (!Objects.equals(currentConfigFingerprint, previousConfigFingerprint)) {
                return "changed configuration script";
            }
        }

        Map<String, String> currentInputs = collectSourceFingerprints(sources);
        if (!previousInputs.keySet().equals(currentInputs.keySet())) {
            return "added or removed source files";
        }
        for (Map.Entry<String, String> entry : currentInputs.entrySet()) {
            String previousFingerprint = previousInputs.get(entry.getKey());
            if (!Objects.equals(previousFingerprint, entry.getValue())) {
                return "changed source code";
            }
        }

        if (!outputDirectory.exists()) {
            return "missing output directory";
        }
        for (Map.Entry<String, String> entry : createdFiles.entrySet()) {
            String relativePath = entry.getKey();
            File outputFile = resolveOutput(outputDirectory, relativePath);
            if (outputFile == null || !outputFile.isFile()) {
                return "missing generated output files";
            }
            try {
                if (!Objects.equals(entry.getValue(), formatSizeAndCrc32(outputFile.toPath()))) {
                    return "modified generated output files";
                }
            } catch (IOException e) {
                return "modified generated output files";
            }
        }

        if (watchOutputDirectoryClasses) {
            Map<String, String> currentSiblingClasses = collectSiblingClassFingerprints(outputDirectory, createdFiles.keySet());
            if (currentSiblingClasses == null || !Objects.equals(siblingClasses, currentSiblingClasses)) {
                return "changed dependency";
            }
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
            File metadataFile = new File(statusDirectory, METADATA_FILENAME);
            if (createdFilesFile.isFile() && metadataFile.isFile()) {
                try {
                    Properties metadata = readProperties(metadataFile);
                    if (Objects.equals(metadata.getProperty("outputDirectory"), normalizePath(outputDirectory))) {
                        Map<String, String> previousOutputs = readStringMap(createdFilesFile);
                        for (Map.Entry<String, String> entry : previousOutputs.entrySet()) {
                            String relativePath = entry.getKey();
                            if (!relativePath.isEmpty()) {
                                File oldFile = resolveOutput(outputDirectory, relativePath);
                                if (oldFile != null && oldFile.isFile() && Objects.equals(entry.getValue(), formatSizeAndCrc32(oldFile.toPath()))) {
                                    if (oldFile.delete()) {
                                        pruneEmptyParentDirectories(outputDirectory, oldFile.getParentFile());
                                    } else if (log != null) {
                                        log.warn("Unable to delete stale output file " + oldFile.getAbsolutePath() + ".");
                                    }
                                }
                            }
                        }
                    }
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
        recordRebuild(sources, classpath, outputDirectory, ignoredClasspathDirectories, filesBeforeBuild, configScript, options, true);
    }

    public void recordIncompleteOutputs(File outputDirectory, Map<String, FileFingerprint> filesBeforeBuild) {
        clearState();
        recordRebuild(Collections.emptySet(), Collections.emptyList(), outputDirectory, Collections.emptySet(),
                filesBeforeBuild, null, Collections.emptyMap(), false);
    }

    private void recordRebuild(Set<File> sources, List<?> classpath, File outputDirectory, Set<File> ignoredClasspathDirectories,
                               Map<String, FileFingerprint> filesBeforeBuild, File configScript, Map<String, String> options,
                               boolean completed) {
        if (statusDirectory == null || outputDirectory == null) {
            return;
        }
        if (filesBeforeBuild == null) {
            clearState();
            return;
        }
        Map<String, FileFingerprint> currentOutputs = snapshotOutputDirectory(outputDirectory);
        if (currentOutputs == null) {
            clearState();
            return;
        }
        if (!statusDirectory.exists() && !statusDirectory.mkdirs()) {
            if (log != null) {
                log.warn("Unable to create incremental build status directory " + statusDirectory.getAbsolutePath() + ".");
            }
            return;
        }

        Properties createdFilesProps = new Properties();
        Properties siblingClassesProps = new Properties();
        for (Map.Entry<String, FileFingerprint> entry : currentOutputs.entrySet()) {
            String relativePath = entry.getKey();
            FileFingerprint currentFingerprint = entry.getValue();
            FileFingerprint beforeFingerprint = filesBeforeBuild.get(relativePath);
            if (beforeFingerprint == null || !beforeFingerprint.equals(currentFingerprint)) {
                createdFilesProps.setProperty(relativePath, currentFingerprint.formatSizeAndCrc32());
            } else if (isClassFile(relativePath)) {
                siblingClassesProps.setProperty(relativePath, currentFingerprint.formatFull());
            }
        }

        Properties inputProps = new Properties();
        for (Map.Entry<String, String> entry : collectSourceFingerprints(sources).entrySet()) {
            inputProps.setProperty(entry.getKey(), entry.getValue());
        }

        Properties metadata = new Properties();
        metadata.setProperty("outputDirectory", normalizePath(outputDirectory));
        metadata.setProperty("classpathDigest", computeClasspathDigest(classpath, outputDirectory, ignoredClasspathDirectories));
        if (configScript != null) {
            metadata.setProperty("configScript.path", normalizePath(configScript));
            metadata.setProperty("configScript.fingerprint", computeFileFingerprintString(configScript));
        }
        for (Map.Entry<String, String> entry : normalizeOptions(options).entrySet()) {
            metadata.setProperty(OPTIONS_KEY_PREFIX + entry.getKey(), entry.getValue());
        }

        try {
            if (completed) {
                writeProperties(new File(statusDirectory, INPUT_FILES_FILENAME), inputProps);
                writeProperties(new File(statusDirectory, SIBLING_CLASSES_FILENAME), siblingClassesProps);
            }
            writeProperties(new File(statusDirectory, CREATED_FILES_FILENAME), createdFilesProps);
            writeProperties(new File(statusDirectory, METADATA_FILENAME), metadata);
        } catch (IOException e) {
            clearState();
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

    private Map<String, String> collectSiblingClassFingerprints(File outputDirectory, final Set<String> createdFiles) {
        if (outputDirectory == null || !outputDirectory.isDirectory()) {
            return Collections.emptyMap();
        }
        final Map<String, String> siblings = new TreeMap<>();
        final Path root = outputDirectory.toPath();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (attrs.isRegularFile() && isClassFile(file.getFileName().toString())) {
                        String relative = root.relativize(file).toString().replace('\\', '/');
                        if (!createdFiles.contains(relative)) {
                            FileFingerprint fp = new FileFingerprint(
                                    attrs.lastModifiedTime().toMillis(),
                                    attrs.size(),
                                    computeCrc32(file));
                            siblings.put(relative, fp.formatFull());
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            if (log != null) {
                log.warn("Unable to inspect output directory " + outputDirectory.getAbsolutePath() + " for sibling class changes.", e);
            }
            return null;
        }
        return siblings;
    }

    protected String computeClasspathDigest(List<?> classpath, File outputDirectory, Set<File> ignoredClasspathDirectories) {
        MessageDigest digest = newSha256();
        if (classpath == null || classpath.isEmpty()) {
            return toHex(digest.digest());
        }
        Set<Path> excludedPaths = new HashSet<>();
        if (outputDirectory != null) {
            excludedPaths.add(Paths.get(normalizePath(outputDirectory)));
        }
        if (ignoredClasspathDirectories != null) {
            for (File ignored : ignoredClasspathDirectories) {
                if (ignored != null) {
                    excludedPaths.add(Paths.get(normalizePath(ignored)));
                }
            }
        }

        for (Object element : classpath) {
            if (element == null) {
                continue;
            }
            File classpathFile = element instanceof File ? (File) element : new File(element.toString());
            Path normalizedPath = Paths.get(normalizePath(classpathFile));
            if (excludedPaths.contains(normalizedPath)) {
                continue;
            }
            updateDigest(digest, "ENTRY:" + normalizedPath + "\n");
            if (classpathFile.isDirectory()) {
                updateDigestForClasspathDirectory(digest, normalizedPath);
            } else if (classpathFile.isFile()) {
                updateDigest(digest, "FILE:" + classpathFingerprint(normalizedPath) + "\n");
            } else {
                updateDigest(digest, "MISSING\n");
            }
        }
        return toHex(digest.digest());
    }

    private static String classpathFingerprint(Path path) {
        try {
            return formatSizeAndCrc32(path);
        } catch (IOException e) {
            return "ERROR:" + System.nanoTime();
        }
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
                        String relative = directory.relativize(file).toString().replace('\\', '/');
                        if (includeResources || isClassFile(fileName) || isArchiveFile(fileName)
                                || relative.startsWith("META-INF/services/") || relative.startsWith("META-INF/groovy/")) {
                            entries.put(relative, classpathFingerprint(file));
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

    protected Map<String, FileFingerprint> snapshotOutputDirectory(File outputDirectory) {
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
            if (log != null) {
                log.warn("Unable to snapshot output directory " + outputDirectory.getAbsolutePath() + "; skipping incremental state persistence.", e);
            }
            return null;
        }
        return snapshot;
    }

    private static String formatSizeAndCrc32(Path file) throws IOException {
        return Files.size(file) + ":" + computeCrc32(file);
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

    private static void pruneEmptyParentDirectories(File rootDirectory, File directory) {
        Path normalizedRoot = rootDirectory.toPath().toAbsolutePath().normalize();
        File current = directory;
        while (current != null) {
            Path normalizedCurrent = current.toPath().toAbsolutePath().normalize();
            if (normalizedCurrent.equals(normalizedRoot) || !normalizedCurrent.startsWith(normalizedRoot)) {
                break;
            }
            File[] remaining = current.listFiles();
            if (remaining == null || remaining.length > 0 || !current.delete()) {
                break;
            }
            current = current.getParentFile();
        }
    }

    private static Map<String, String> collectSourceFingerprints(Set<File> sources) {
        if (sources == null || sources.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> fingerprints = new TreeMap<>();
        for (File source : sources) {
            if (source != null) {
                fingerprints.put(normalizePath(source), computeFileFingerprintString(source));
            }
        }
        return fingerprints;
    }

    private static String computeFileFingerprintString(File file) {
        if (file == null || !file.isFile()) {
            return "MISSING";
        }
        Path path = file.toPath();
        try {
            return Files.size(path) + ":" + Files.getLastModifiedTime(path).toMillis() + ":" + computeCrc32(path);
        } catch (IOException e) {
            return "ERROR:" + System.nanoTime();
        }
    }

    private static File resolveOutput(File directory, String relativePath) {
        try {
            Path root = directory.toPath().toAbsolutePath().normalize();
            Path path = root.resolve(relativePath);
            if (!path.startsWith(root) || !path.equals(path.normalize())) {
                return null;
            }
            for (Path current = path; !current.equals(root); current = current.getParent()) {
                if (Files.isSymbolicLink(current)) {
                    return null;
                }
            }
            return path.toFile();
        } catch (java.nio.file.InvalidPathException e) {
            return null;
        }
    }

    private static String normalizePath(File file) {
        Path path = file.toPath().toAbsolutePath().normalize();
        Deque<Path> missingSegments = new ArrayDeque<>();
        Path current = path;
        while (current != null && !Files.exists(current)) {
            Path fileName = current.getFileName();
            if (fileName == null) {
                return path.toString();
            }
            missingSegments.addFirst(fileName);
            current = current.getParent();
        }
        if (current == null) {
            return path.toString();
        }
        try {
            Path resolved = current.toRealPath();
            for (Path segment : missingSegments) {
                resolved = resolved.resolve(segment);
            }
            return resolved.toString();
        } catch (IOException ignored) {
            return path.toString();
        }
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

    private static Map<String, String> readStringMap(File file) throws IOException {
        Properties props = readProperties(file);
        Map<String, String> map = new TreeMap<>();
        for (String key : props.stringPropertyNames()) {
            map.put(key, props.getProperty(key, ""));
        }
        return map;
    }

    private static Properties readProperties(File file) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file.toPath())) {
            props.load(in);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid properties in " + file, e);
        }
        return props;
    }

    private static void writeProperties(File file, Properties props) throws IOException {
        try (OutputStream out = Files.newOutputStream(file.toPath())) {
            props.store(out, null);
        }
    }

    private static String shortHash(String value) {
        MessageDigest digest = newSha256();
        updateDigest(digest, value);
        return toHex(digest.digest()).substring(0, 16);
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

        String formatSizeAndCrc32() {
            return size + ":" + crc32;
        }

        String formatFull() {
            return size + ":" + lastModified + ":" + crc32;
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
