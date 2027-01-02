package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.ArtifactUtils;
import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.DefaultDependencyResolutionRequest;
import org.apache.maven.project.DependencyResolutionException;
import org.apache.maven.project.DependencyResolutionResult;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectDependenciesResolver;
import org.apache.maven.shared.model.fileset.FileSet;
import org.apache.maven.shared.model.fileset.util.FileSetManager;
import org.apache.maven.toolchain.Toolchain;
import org.codehaus.gmavenplus.javaparser.LanguageLevel;
import org.codehaus.gmavenplus.model.GroovyDocConfiguration;
import org.codehaus.gmavenplus.model.IncludeClasspath;
import org.codehaus.gmavenplus.model.Link;
import org.codehaus.gmavenplus.model.Scopes;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ForkedGroovyCompiler;
import org.codehaus.gmavenplus.util.GroovyCompiler;
import org.codehaus.gmavenplus.util.IncrementalBuildTracker;
import org.eclipse.aether.artifact.ArtifactProperties;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.util.artifact.JavaScopes;
import org.eclipse.aether.util.filter.DependencyFilterUtils;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.SortedSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;


/**
 * The base GroovyDoc mojo, which all GroovyDoc mojos extend.
 *
 * @author Keegan Witt
 */
public abstract class AbstractGroovyDocMojo extends AbstractGroovySourcesMojo {

    /**
     * Groovy 1.6.0 RC-1 version.
     */
    protected static final Version GROOVY_1_6_0_RC1 = new Version(1, 6, 0, "RC-1");

    /**
     * Groovy 1.5.8 version.
     */
    protected static final Version GROOVY_1_5_8 = new Version(1, 5, 8);

    /**
     * The window title.
     */
    @Parameter(defaultValue = "Groovy Documentation")
    protected String windowTitle;

    /**
     * The page title.
     */
    @Parameter(defaultValue = "Groovy Documentation")
    protected String docTitle;

    /**
     * The page footer.
     */
    @Parameter(defaultValue = "Groovy Documentation")
    protected String footer;

    /**
     * The Java language level to use for GroovyDoc generation.
     */
    @Parameter
    protected LanguageLevel languageLevel;

    /**
     * The page header.
     */
    @Parameter(defaultValue = "Groovy Documentation")
    protected String header;

    /**
     * Whether to display the author in the generated GroovyDoc.
     */
    @Parameter(defaultValue = "true")
    protected boolean displayAuthor;

    /**
     * The HTML file to be used for overview documentation.
     */
    @Parameter
    protected File overviewFile;

    /**
     * The stylesheet file (absolute path) to copy to output directory (will overwrite default stylesheet.css).
     */
    @Parameter
    protected File stylesheetFile;

    /**
     * The encoding of stylesheetFile.
     */
    @Parameter(defaultValue = "${project.build.sourceEncoding}")
    protected String stylesheetEncoding;

    /**
     * The scope to generate GroovyDoc for. Should be one of:
     * <ul>
     *   <li>"public"</li>
     *   <li>"protected"</li>
     *   <li>"package"</li>
     *   <li>"private"</li>
     * </ul>
     */
    @Parameter(defaultValue = "private")
    protected String scope;

    /**
     * Links to include in the generated GroovyDoc (key is link href, value is comma-separated packages to use that link).
     *
     * @since 1.0-beta-2
     */
    @Parameter
    protected List<Link> links;

    /**
     * Flag to allow GroovyDoc generation to be skipped.
     *
     * @since 1.6
     */
    @Parameter(property = "skipGroovydoc", defaultValue = "false")
    protected boolean skipGroovyDoc;

    /**
     * What classpath to include. One of
     * <ul>
     *   <li>PROJECT_ONLY</li>
     *   <li>PROJECT_AND_PLUGIN</li>
     *   <li>PLUGIN_ONLY</li>
     * </ul>
     * Uses the same scope as the required dependency resolution of this mojo. Use only if you know what you're doing.
     *
     * @since 1.8.0
     */
    @Parameter(defaultValue = "PROJECT_ONLY")
    protected IncludeClasspath includeClasspath;

    /**
     * Override the default Groovydoc default top-level templates. Uses Groovy's standard templates by default.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String[] defaultDocTemplates = null;

    /**
     * Override the default Groovydoc package-level templates. Uses Groovy's standard templates by default.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String[] defaultPackageTemplates = null;

    /**
     * Override the default Groovydoc class-level templates. Uses Groovy's standard templates by default.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String[] defaultClassTemplates = null;

    /**
     * Allows you to override the class that is normally org.codehaus.groovy.tools.groovydoc.GroovyDocTool, for use when
     * creating custom GroovyDoc implementations.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String groovyDocToolClass = null;

    /**
     * Allows you to override the class that is normally org.codehaus.groovy.tools.groovydoc.OutputTool, for use when
     * creating custom GroovyDoc implementations.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String outputToolClass = null;

    /**
     * Allows you to override the class that is normally org.codehaus.groovy.tools.groovydoc.FileOutputTool, for use
     * when creating custom GroovyDoc implementations.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String fileOutputToolClass = null;

    /**
     * Allows you to override the class that is normally org.codehaus.groovy.tools.groovydoc.ResourceManager, for use
     * when creating custom GroovyDoc implementations.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String resourceManagerClass = null;

    /**
     * Allows you to override the class that is normally org.codehaus.groovy.tools.groovydoc.ClasspathResourceManager,
     * for use when creating custom GroovyDoc implementations.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String classpathResourceManagerClass = null;

    /**
     * Allows you to override the class that is normally org.codehaus.groovy.tools.groovydoc.LinkArgument (or
     * org.codehaus.groovy.ant.Groovydoc$LinkArgument for Groovy older than 1.6-RC-2), for use when creating custom
     * GroovyDoc implementations.
     *
     * @since 1.10.1
     */
    @Parameter
    protected String linkArgumentClass = null;

    /**
     * Enable attaching GroovyDoc annotation. Requires Groovy 3.0.0 alpha-4 or newer.
     *
     * @since 1.11.0
     */
    @Parameter(defaultValue = "false")
    protected boolean attachGroovyDocAnnotation;

    /**
     * The syntax highlighter to use.
     *
     * @since 5.0.0
     */
    @Parameter
    protected String syntaxHighlighter;

    /**
     * The theme to use.
     *
     * @since 5.0.0
     */
    @Parameter
    protected String theme;

    /**
     * Whether to show internal classes.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "false")
    protected boolean showInternal;

    /**
     * Whether to generate an index.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "false")
    protected boolean noIndex;

    /**
     * Whether to generate a deprecated list.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "false")
    protected boolean noDeprecatedList;

    /**
     * Whether to generate a help page.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "false")
    protected boolean noHelp;

    /**
     * Whether to include a timestamp.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "false")
    protected boolean noTimestamp;

    /**
     * Whether to include a version stamp.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "false")
    protected boolean noVersionStamp;

    /**
     * Whether to process scripts.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "true")
    protected boolean processScripts = true;

    /**
     * Whether to include main for scripts.
     *
     * @since 5.0.0
     */
    @Parameter(defaultValue = "true")
    protected boolean includeMainForScripts = true;

    /**
     * The charset to use.
     *
     * @since 5.0.0
     */
    @Parameter
    protected String charset;

    /**
     * The file encoding to use.
     *
     * @since 5.0.0
     */
    @Parameter
    protected String fileEncoding;

    /**
     * Additional stylesheets to include.
     *
     * @since 5.0.0
     */
    @Parameter
    protected List<File> addStylesheet;

    /**
     * The pre-language to use.
     *
     * @since 5.0.0
     */
    @Parameter
    protected String preLanguage;

    /**
     * The Maven ToolchainManager.
     */
    @javax.inject.Inject
    protected org.apache.maven.toolchain.ToolchainManager toolchainManager;

    /**
     * Skip GroovyDoc generation when module inputs and generated documentation are unchanged.
     *
     * @since 6.0.0
     */
    @Parameter(property = "useIncrementalGroovyDoc", defaultValue = "false")
    protected boolean useIncrementalGroovyDoc;

    /**
     * Generates the GroovyDoc for the specified sources.
     *
     * @param sourceDirectories The source directories to generate GroovyDoc for
     * @param classpath         The classpath to use for compilation
     * @param outputDirectory   The directory to save the generated GroovyDoc in
     * @throws ClassNotFoundException    when a class needed for GroovyDoc generation cannot be found
     * @throws InstantiationException    when a class needed for GroovyDoc generation cannot be instantiated
     * @throws IllegalAccessException    when a method needed for GroovyDoc generation cannot be accessed
     * @throws InvocationTargetException when a reflection invocation needed for GroovyDoc generation cannot be completed
     * @throws MalformedURLException     when a classpath element provides a malformed URL
     * @throws MojoExecutionException    when a colliding aggregate source cannot be staged
     */
    protected synchronized void doGroovyDocGeneration(final FileSet[] sourceDirectories, final List<?> classpath, final File outputDirectory) throws ClassNotFoundException, InvocationTargetException, IllegalAccessException, InstantiationException, MalformedURLException, MojoExecutionException {
        if (skipGroovyDoc) {
            getLog().info("Skipping generation of GroovyDoc because ${skipGroovydoc} was set to true.");
            return;
        }

        boolean aggregate = isAggregateGroovyDoc();
        IncrementalBuildTracker tracker = createIncrementalBuildTracker(outputDirectory);
        if (sourceDirectories == null || sourceDirectories.length == 0) {
            if (aggregate) {
                tracker.cleanPreviousOutputs(outputDirectory);
            }
            getLog().info("No source directories specified for GroovyDoc generation. Skipping.");
            return;
        }

        GroovyDocConfiguration configuration = new GroovyDocConfiguration(sourceDirectories, classpath, outputDirectory);
        Map<String, File> stagedSources = new HashMap<>();
        Map<String, File> selectedSources = aggregate
                ? GroovyCompiler.collectAggregateGroovyDocSources(sourceDirectories, new FileSetManager(), stagedSources) : null;
        if (selectedSources != null) {
            if (selectedSources.isEmpty()) {
                tracker.cleanPreviousOutputs(outputDirectory);
                getLog().info("No matching sources for aggregated GroovyDoc. Skipping generation.");
                return;
            }
            configuration.setSelectedSources(new ArrayList<>(selectedSources.keySet()));
        }
        configuration.setIncludeClasspath(includeClasspath);
        configuration.setDocProperties(setupProperties());
        configuration.setLinks(links);

        configuration.setAttachGroovyDocAnnotation(attachGroovyDocAnnotation);
        configuration.setDefaultDocTemplates(validTemplates(defaultDocTemplates));
        configuration.setDefaultPackageTemplates(validTemplates(defaultPackageTemplates));
        configuration.setDefaultClassTemplates(validTemplates(defaultClassTemplates));
        configuration.setGroovyDocToolClass(groovyDocToolClass);
        configuration.setOutputToolClass(outputToolClass);
        configuration.setFileOutputToolClass(fileOutputToolClass);
        configuration.setResourceManagerClass(resourceManagerClass);
        configuration.setClasspathResourceManagerClass(classpathResourceManagerClass);
        configuration.setLinkArgumentClass(linkArgumentClass);
        configuration.setWindowTitle(windowTitle);
        configuration.setDocTitle(docTitle);
        configuration.setFooter(footer);
        configuration.setHeader(header);
        configuration.setDisplayAuthor(displayAuthor);
        configuration.setOverviewFile(overviewFile);
        configuration.setLanguageLevel(languageLevel != null ? languageLevel.toString() : null);

        configuration.setScope(scope);
        configuration.setPreLanguage(preLanguage);

        Toolchain toolchain = toolchainManager != null
                ? toolchainManager.getToolchainFromBuildContext("jdk", session) : null;
        String executable = resolveJavaExecutable(toolchain);
        Set<File> inputs = new HashSet<>();
        Map<String, String> options = new HashMap<>();
        List<?> effectiveClasspath = Collections.emptyList();
        Map<String, IncrementalBuildTracker.FileFingerprint> before = null;
        if (useIncrementalGroovyDoc) {
            collectInputs(configuration, executable, selectedSources, inputs, options);
            effectiveClasspath = getEffectiveIncrementalClasspath(classpath, includeClasspath);
            String cause = tracker.detectRebuildCause(inputs, effectiveClasspath, outputDirectory,
                    Collections.emptySet(), false, null, options);
            if (cause == null) {
                getLog().info("Skipping GroovyDoc generation - documentation is up to date.");
                return;
            }
            getLog().debug("Regenerating GroovyDoc due to " + cause + ".");
        }
        if (useIncrementalGroovyDoc || aggregate) {
            before = tracker.prepareForRebuild(outputDirectory);
        } else {
            tracker.clearState();
        }

        boolean generated = false;
        boolean stylesheetsReady = false;
        Path stagedRoot = null;
        try {
            if (!stagedSources.isEmpty()) {
                try {
                    stagedRoot = Files.createTempDirectory("gmavenplus-groovydoc-");
                    stageGroovyDocSources(configuration, stagedSources, stagedRoot);
                } catch (IOException e) {
                    throw new MojoExecutionException("Unable to stage colliding sources for aggregated GroovyDoc.", e);
                }
            }
            if (executable != null) {
                getLog().info("Toolchain in gmavenplus-plugin: " + toolchain);
                generated = performForkedGroovyDocGeneration(configuration, executable);
            } else {
                getLog().info("Performing in-process GroovyDoc generation");
                generated = performInProcessGroovyDocGeneration(configuration);
            }
            if (generated) {
                boolean copied = stylesheetFile == null || copyStylesheet(stylesheetFile, outputDirectory, "stylesheet.css");
                if (addStylesheet != null) {
                    for (File file : addStylesheet) {
                        copied &= copyStylesheet(file, outputDirectory, file.getName());
                    }
                }
                stylesheetsReady = copied;
            }
        } finally {
            if (stagedRoot != null) {
                try {
                    org.codehaus.plexus.util.FileUtils.deleteDirectory(stagedRoot.toFile());
                } catch (IOException e) {
                    getLog().warn("Unable to delete staged GroovyDoc sources in " + stagedRoot + ".", e);
                }
            }
            if ((useIncrementalGroovyDoc || aggregate) && outputDirectory.isDirectory()) {
                if (useIncrementalGroovyDoc && stylesheetsReady) {
                    tracker.recordRebuildSuccess(inputs, effectiveClasspath, outputDirectory, Collections.emptySet(), before, null, options);
                } else if (aggregate || generated) {
                    tracker.recordIncompleteOutputs(outputDirectory, before);
                }
            }
        }
    }

    protected boolean isAggregateGroovyDoc() {
        return false;
    }

    private void stageGroovyDocSources(GroovyDocConfiguration configuration, Map<String, File> stagedSources,
                                       Path stagedRoot) throws IOException {
        for (Map.Entry<String, File> source : stagedSources.entrySet()) {
            Path destination = stagedRoot.resolve(source.getKey()).normalize();
            if (!destination.startsWith(stagedRoot) || destination.equals(stagedRoot)) {
                throw new IOException("Invalid staged GroovyDoc source path " + source.getKey() + ".");
            }
            Files.createDirectories(destination.getParent());
            Files.copy(source.getValue().toPath(), destination);
        }
        FileSet[] roots = configuration.getSourceDirectories();
        FileSet[] extendedRoots = Arrays.copyOf(roots, roots.length + 1);
        FileSet stagedFiles = new FileSet();
        stagedFiles.setDirectory(stagedRoot.toString());
        extendedRoots[roots.length] = stagedFiles;
        configuration.setSourceDirectories(extendedRoots);
    }

    @Override
    protected IncrementalBuildTracker createIncrementalBuildTracker(File outputDirectory) {
        return createIncrementalBuildTracker(outputDirectory, "groovydoc", "shared", true);
    }

    private void collectInputs(GroovyDocConfiguration configuration, String executable, Map<String, File> selectedSources,
                               Set<File> inputs, Map<String, String> options) {
        FileSetManager manager = new FileSetManager();
        FileSet[] roots = configuration.getSourceDirectories();
        List<String> sources = selectedSources != null ? configuration.getSelectedSources()
                : GroovyCompiler.collectGroovyDocSources(roots, manager);
        for (String source : sources) {
            options.put("source." + source, "included");
        }
        if (selectedSources != null) {
            inputs.addAll(selectedSources.values());
        }
        for (int i = 0; i < roots.length; i++) {
            String directory = roots[i].getDirectory();
            options.put("root." + i, directory);
            if (selectedSources == null) {
                for (String source : sources) {
                    File file = new File(directory, source);
                    if (file.isFile()) {
                        inputs.add(file);
                    }
                }
            }
            FileSet docs = new FileSet();
            docs.setDirectory(directory);
            docs.addInclude("**/package.html");
            docs.addInclude("**/overview.html");
            docs.addInclude("**/package-info.java");
            docs.addInclude("**/package-info.groovy");
            for (String path : manager.getIncludedFiles(docs)) {
                inputs.add(new File(directory, path));
            }
        }
        configuration.getDocProperties().forEach((key, value) -> options.put("doc." + key, value.toString()));
        addJavaOptions(options, executable);
        options.put("includeClasspath", String.valueOf(includeClasspath));
        options.put("attachGroovyDocAnnotation", Boolean.toString(attachGroovyDocAnnotation));
        options.put("languageLevel", configuration.getLanguageLevel());
        options.put("scope", scope);
        options.put("preLanguage", preLanguage);
        options.put("stylesheetEncoding", stylesheetEncoding);
        options.put("groovyDocToolClass", groovyDocToolClass);
        options.put("outputToolClass", outputToolClass);
        options.put("fileOutputToolClass", fileOutputToolClass);
        options.put("resourceManagerClass", resourceManagerClass);
        options.put("classpathResourceManagerClass", classpathResourceManagerClass);
        options.put("linkArgumentClass", linkArgumentClass);
        if (overviewFile != null) {
            inputs.add(overviewFile);
        }
        if (stylesheetFile != null) {
            inputs.add(stylesheetFile);
            options.put("stylesheet", stylesheetFile.getAbsolutePath());
        }
        if (addStylesheet != null) {
            inputs.addAll(addStylesheet);
            for (int i = 0; i < addStylesheet.size(); i++) {
                options.put("stylesheet." + i, addStylesheet.get(i).getAbsolutePath());
            }
        }
        if (links != null) {
            for (int i = 0; i < links.size(); i++) {
                options.put("href." + i, links.get(i).getHref());
                options.put("packages." + i, links.get(i).getPackages());
            }
        }
        collectTemplates("docTemplates", configuration.getDefaultDocTemplates(), inputs, options);
        collectTemplates("packageTemplates", configuration.getDefaultPackageTemplates(), inputs, options);
        collectTemplates("classTemplates", configuration.getDefaultClassTemplates(), inputs, options);
    }

    private static String[] validTemplates(String[] templates) {
        return templates == null ? null : java.util.Arrays.stream(templates)
                .filter(template -> template != null && !template.trim().isEmpty())
                .toArray(String[]::new);
    }

    private void collectTemplates(String key, String[] templates, Set<File> inputs, Map<String, String> options) {
        if (templates != null) {
            options.put(key, Integer.toString(templates.length));
            for (int i = 0; i < templates.length; i++) {
                options.put(key + "." + i, templates[i]);
                File file = new File(templates[i]);
                if (!file.isAbsolute() && project != null && project.getBasedir() != null) {
                    file = new File(project.getBasedir(), templates[i]);
                }
                if (file.isFile()) {
                    inputs.add(file);
                }
            }
        }
    }

    protected boolean performInProcessGroovyDocGeneration(GroovyDocConfiguration configuration) throws ClassNotFoundException, InvocationTargetException, IllegalAccessException, InstantiationException, MalformedURLException {
        setupClassWrangler(configuration.getClasspath(), includeClasspath);
        try {
            classWrangler.logGroovyVersion(mojoExecution != null && mojoExecution.getMojoDescriptor() != null
                    ? mojoExecution.getMojoDescriptor().getGoal() : getClass().getSimpleName());
            logPluginClasspath();

            if (!groovyVersionSupportsAction()) {
                getLog().error("Your Groovy version (" + classWrangler.getGroovyVersionString() + ") doesn't support GroovyDoc. The minimum version of Groovy required is " + minGroovyVersion + ". Skipping GroovyDoc generation.");
                return false;
            }

            GroovyCompiler compiler = new GroovyCompiler(classWrangler, getLog());
            return compiler.generateGroovyDocIfSupported(configuration);
        } finally {
            closeClassWrangler();
        }
    }

    protected boolean performForkedGroovyDocGeneration(GroovyDocConfiguration configuration, String javaExecutable) throws InvocationTargetException {
        try {
             // Write configuration to file
            File configFile = File.createTempFile("groovy-doc-config", ".ser");
            configFile.deleteOnExit();
            try (java.io.ObjectOutputStream oos = new java.io.ObjectOutputStream(java.nio.file.Files.newOutputStream(configFile.toPath()))) {
                oos.writeObject(configuration);
            }

            // Build classpath for forked process (plugin + dependencies)
            String forkClasspath = buildForkClasspath();

            List<String> command = new ArrayList<>();
            command.add(javaExecutable);
            command.add("-cp");
            command.add(forkClasspath);
            command.add("org.codehaus.gmavenplus.util.ForkedGroovyCompiler");
            command.add(configFile.getAbsolutePath());

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.inheritIO();
            Process process = pb.start();
            int exitCode = process.waitFor();

            if (exitCode == ForkedGroovyCompiler.SKIPPED) {
                return false;
            }
            if (exitCode != 0) {
                throw new InvocationTargetException(new RuntimeException("Forked GroovyDoc generation failed with exit code " + exitCode));
            }
            return true;
        } catch (IOException | InterruptedException e) {
            throw new InvocationTargetException(e);
        }
    }

    protected String buildForkClasspath() {
        StringBuilder cp = new StringBuilder();
        if (pluginDescriptor != null && pluginDescriptor.getPluginArtifact() != null) {
            cp.append(pluginDescriptor.getPluginArtifact().getFile().getAbsolutePath());
        } else {
            try {
                cp.append(new File(ForkedGroovyCompiler.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
            } catch (java.net.URISyntaxException e) {
                throw new IllegalStateException("Unable to locate the forked GroovyDoc compiler.", e);
            }
        }

        List<Artifact> artifacts = pluginDescriptor != null ? pluginDescriptor.getArtifacts() : pluginArtifacts;
        if (artifacts != null) {
            for (Artifact artifact : artifacts) {
                cp.append(File.pathSeparator).append(artifact.getFile().getAbsolutePath());
            }
        }

        // Add maven-plugin-api jar which is 'provided' so not in getArtifacts()
        try {
            Class<?> logClass = org.apache.maven.plugin.logging.Log.class;
            java.security.CodeSource codeSource = logClass.getProtectionDomain().getCodeSource();
            if (codeSource != null) {
                String logJar = new File(codeSource.getLocation().toURI()).getAbsolutePath();
                cp.append(File.pathSeparator).append(logJar);
            }
        } catch (Exception e) {
            getLog().warn("Could not find maven-plugin-api jar to add to fork classpath", e);
        }

        return cp.toString();
    }

    /**
     * Sets up the documentation properties.
     *
     * @return the documentation properties
     */
    protected Properties setupProperties() {
        Properties properties = new Properties();
        properties.setProperty("windowTitle", windowTitle);
        properties.setProperty("docTitle", docTitle);
        properties.setProperty("footer", footer);
        properties.setProperty("header", header);
        properties.setProperty("author", Boolean.toString(displayAuthor));
        properties.setProperty("overviewFile", overviewFile != null ? overviewFile.getAbsolutePath() : "");
        if (syntaxHighlighter != null) {
            properties.setProperty("syntaxHighlighter", syntaxHighlighter);
        }
        if (theme != null) {
            properties.setProperty("theme", theme);
        }
        properties.setProperty("showInternal", Boolean.toString(showInternal));
        properties.setProperty("noIndex", Boolean.toString(noIndex));
        properties.setProperty("noDeprecatedList", Boolean.toString(noDeprecatedList));
        properties.setProperty("noHelp", Boolean.toString(noHelp));
        properties.setProperty("timestamp", Boolean.toString(!noTimestamp));
        properties.setProperty("versionStamp", Boolean.toString(!noVersionStamp));
        properties.setProperty("processScripts", Boolean.toString(processScripts));
        properties.setProperty("includeMainForScripts", Boolean.toString(includeMainForScripts));
        if (charset != null) {
            properties.setProperty("charset", charset);
        }
        if (fileEncoding != null) {
            properties.setProperty("fileEncoding", fileEncoding);
        }
        if (addStylesheet != null && !addStylesheet.isEmpty()) {
            StringBuilder basenames = new StringBuilder();
            for (int i = 0; i < addStylesheet.size(); i++) {
                basenames.append(addStylesheet.get(i).getName());
                if (i < addStylesheet.size() - 1) {
                    basenames.append(",");
                }
            }
            properties.setProperty("additionalStylesheets", basenames.toString());
        }
        try {
            Scopes scopeVal = Scopes.valueOf(scope.toUpperCase());
            if (scopeVal.equals(Scopes.PUBLIC)) {
                properties.setProperty("publicScope", "true");
            } else if (scopeVal.equals(Scopes.PROTECTED)) {
                properties.setProperty("protectedScope", "true");
            } else if (scopeVal.equals(Scopes.PACKAGE)) {
                properties.setProperty("packageScope", "true");
            } else if (scopeVal.equals(Scopes.PRIVATE)) {
                properties.setProperty("privateScope", "true");
            }
        } catch (IllegalArgumentException e) {
            getLog().warn("Scope (" + scope + ") was not recognized. Skipping argument.");
        }

        return properties;
    }


    /**
     * Copies the stylesheet to the specified output directory.
     *
     * @param file            The stylesheet file to copy
     * @param outputDirectory The output directory to copy the stylesheet to
     * @param outputName      The name of the output file
     * @return whether the stylesheet was copied
     */
    protected boolean copyStylesheet(final File file, final File outputDirectory, final String outputName) {
        getLog().info("Using stylesheet from " + file.getAbsolutePath() + ".");
        try {
            Charset encoding = stylesheetEncoding == null
                    ? Charset.defaultCharset() : Charset.forName(stylesheetEncoding);
            StringBuilder css = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(Files.newInputStream(file.toPath()), encoding))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    css.append(line).append("\n");
                }
            }
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                    Files.newOutputStream(new File(outputDirectory, outputName).toPath()), encoding))) {
                writer.write(css.toString());
            }
            return true;
        } catch (IOException | IllegalArgumentException e) {
            getLog().warn("Unable to copy specified stylesheet (" + file.getAbsolutePath() + ").");
            return false;
        }
    }

    protected boolean isExecutionRoot() {
        return project != null && project.isExecutionRoot();
    }

    protected List<MavenProject> getAggregateProjects(final List<MavenProject> reactorProjects) {
        if (reactorProjects != null && !reactorProjects.isEmpty()) {
            return reactorProjects;
        }
        return project != null ? Collections.singletonList(project) : Collections.emptyList();
    }

    protected FileSet[] getAggregateFilesets(final List<MavenProject> reactorProjects, final FileSet[] fromSources, final boolean includeJavaSources) {
        List<FileSet> aggregated = new ArrayList<>();
        if (fromSources != null) {
            aggregated.addAll(Arrays.asList(fromSources));
        }
        for (MavenProject aggregateProject : getAggregateProjects(reactorProjects)) {
            FileSet[] projectFileSets = fromSources != null
                    ? getFilesets(aggregateProject, new FileSet[0], includeJavaSources)
                    : getFilesets(aggregateProject, null, includeJavaSources);
            addExistingFileSets(aggregated, projectFileSets);
        }
        return aggregated.toArray(new FileSet[aggregated.size()]);
    }

    protected FileSet[] getAggregateTestFilesets(final List<MavenProject> reactorProjects, final FileSet[] fromSources, final boolean includeJavaSources) {
        List<FileSet> aggregated = new ArrayList<>();
        if (fromSources != null) {
            aggregated.addAll(Arrays.asList(fromSources));
        }
        for (MavenProject aggregateProject : getAggregateProjects(reactorProjects)) {
            FileSet[] projectFileSets = fromSources != null
                    ? getTestFilesets(aggregateProject, new FileSet[0], includeJavaSources)
                    : getTestFilesets(aggregateProject, null, includeJavaSources);
            addExistingFileSets(aggregated, projectFileSets);
        }
        return aggregated.toArray(new FileSet[aggregated.size()]);
    }

    protected SortedSet<File> getAggregateFiles(final List<MavenProject> reactorProjects, final FileSet[] fromSources, final boolean includeJavaSources) {
        return getFilesFromFilesets(getAggregateFilesets(reactorProjects, fromSources, includeJavaSources));
    }

    protected SortedSet<File> getAggregateTestFiles(final List<MavenProject> reactorProjects, final FileSet[] fromSources, final boolean includeJavaSources) {
        return getFilesFromFilesets(getAggregateTestFilesets(reactorProjects, fromSources, includeJavaSources));
    }

    protected List<String> getAggregateRuntimeClasspathElements(final List<MavenProject> reactorProjects) throws DependencyResolutionRequiredException {
        Set<String> classpath = new LinkedHashSet<>();
        for (MavenProject aggregateProject : getAggregateProjects(reactorProjects)) {
            List<String> elements = aggregateProject.getRuntimeClasspathElements();
            if (elements != null) {
                classpath.addAll(elements);
            }
        }
        return new ArrayList<>(classpath);
    }

    protected List<String> getAggregateTestClasspathElements(final List<MavenProject> reactorProjects) throws DependencyResolutionRequiredException {
        Set<String> classpath = new LinkedHashSet<>();
        for (MavenProject aggregateProject : getAggregateProjects(reactorProjects)) {
            List<String> elements = aggregateProject.getTestClasspathElements();
            if (elements != null) {
                classpath.addAll(elements);
            }
        }
        return new ArrayList<>(classpath);
    }

    protected List<String> getAggregateReportClasspathElements(final List<MavenProject> reactorProjects,
                                                               final ProjectDependenciesResolver resolver,
                                                               final boolean testSources) throws MojoExecutionException {
        List<MavenProject> aggregateProjects = getAggregateProjects(reactorProjects);
        Set<String> reactorArtifactKeys = aggregateProjects.stream()
                .map(reactorProject -> ArtifactUtils.key(reactorProject.getGroupId(), reactorProject.getArtifactId(), reactorProject.getVersion()))
                .collect(Collectors.toSet());
        Set<String> classpath = new LinkedHashSet<>();
        for (MavenProject aggregateProject : aggregateProjects) {
            String testOutputDirectory = aggregateProject.getBuild().getTestOutputDirectory();
            if (testSources && testOutputDirectory != null) {
                classpath.add(testOutputDirectory);
            }
            String outputDirectory = aggregateProject.getBuild().getOutputDirectory();
            if (outputDirectory != null) {
                classpath.add(outputDirectory);
            }
            if (aggregateProject.getDependencies().isEmpty()) {
                continue;
            }

            DefaultDependencyResolutionRequest request = new DefaultDependencyResolutionRequest(
                    aggregateProject, session.getRepositorySession());
            if (!testSources) {
                request.setResolutionFilter(DependencyFilterUtils.classpathFilter(JavaScopes.RUNTIME));
            }
            DependencyResolutionResult result;
            try {
                result = resolver.resolve(request);
            } catch (DependencyResolutionException e) {
                result = e.getResult();
                if (result == null || !result.getCollectionErrors().isEmpty() || result.getUnresolvedDependencies().isEmpty()
                        || !result.getUnresolvedDependencies().stream().allMatch(dependency -> {
                            org.eclipse.aether.artifact.Artifact artifact = dependency.getArtifact();
                            return reactorArtifactKeys.contains(ArtifactUtils.key(artifact.getGroupId(), artifact.getArtifactId(), artifact.getVersion()));
                        })) {
                    throw new MojoExecutionException("Unable to resolve GroovyDoc dependencies for " + aggregateProject.getId(), e);
                }
            }
            for (Dependency dependency : result.getResolvedDependencies()) {
                org.eclipse.aether.artifact.Artifact artifact = dependency.getArtifact();
                if (artifact.getFile() != null && Boolean.parseBoolean(artifact.getProperty(ArtifactProperties.CONSTITUTES_BUILD_PATH, ""))) {
                    classpath.add(artifact.getFile().getPath());
                }
            }
        }
        return new ArrayList<>(classpath);
    }

    protected boolean canGenerateAggregateJar(final Supplier<SortedSet<File>> sources, final File outputDirectory) {
        if (skipGroovyDoc) {
            getLog().info("Skipping aggregated GroovyDoc JAR because ${skipGroovydoc} was set to true.");
            return false;
        }
        if (sources.get().isEmpty()) {
            createIncrementalBuildTracker(outputDirectory).cleanPreviousOutputs(outputDirectory);
            getLog().info("No matching sources for aggregated GroovyDoc. Skipping JAR creation.");
            return false;
        }
        return true;
    }

    private void addExistingFileSets(final List<FileSet> target, final FileSet[] candidates) {
        for (FileSet candidate : candidates) {
            if (candidate.getDirectory() != null && new File(candidate.getDirectory()).isDirectory()) {
                target.add(candidate);
            }
        }
    }

}
