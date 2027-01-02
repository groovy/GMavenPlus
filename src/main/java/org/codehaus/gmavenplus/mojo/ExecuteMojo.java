package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.execution.AbstractExecutionListener;
import org.apache.maven.execution.ExecutionEvent;
import org.apache.maven.execution.ExecutionListener;
import org.apache.maven.execution.MavenExecutionRequest;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.codehaus.gmavenplus.util.FileUtils;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.codehaus.gmavenplus.util.ReflectionUtils.findConstructor;
import static org.codehaus.gmavenplus.util.ReflectionUtils.findMethod;
import static org.codehaus.gmavenplus.util.ReflectionUtils.invokeConstructor;
import static org.codehaus.gmavenplus.util.ReflectionUtils.invokeMethod;


/**
 * Executes Groovy scripts (in the pom or external), bound to the current project.
 * Note that this mojo requires Groovy &gt;= 1.5.0.
 * Note that it references the plugin classloader to pull in dependencies Groovy didn't include
 * (for things like Ant for AntBuilder and Ivy for @grab).
 * These dependencies are now optional and must be provided by the user if needed.
 *
 * @author Keegan Witt
 * @since 1.0-beta-1
 */
@Mojo(name = "execute", requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public class ExecuteMojo extends AbstractToolsMojo {

    /**
     * Groovy 4.0.0-RC-1 version.
     */
    protected static final Version GROOVY_4_0_0_RC1 = new Version(4, 0, 0, "RC-1");

    /**
     * Groovy 1.7.0 version.
     */
    protected static final Version GROOVY_1_7_0 = new Version(1, 7, 0);

    /**
     * Groovy scripts to run (in order). Can be a script body, a {@link java.net.URL URL} to a script
     * (local or remote), or a filename.
     */
    @Parameter(required = true, property = "scripts")
    protected String[] scripts;

    /**
     * Additional Groovy source files, source directories, JARs, or {@link java.net.URL URL}s to add to the
     * script execution classpath. Directories and JARs are added to the shell's classloader so Groovy sources
     * within them are compiled on demand; individual Groovy source files and URLs are parsed into the shell's
     * classloader before scripts are executed.
     *
     * @since 6.0.0
     */
    @Parameter(property = "scriptClasspath")
    protected String[] scriptClasspath;

    /**
     * Groovy scripts to compile (using <code>GroovyClassLoader.parseClass()</code>), instantiate
     * (using <code>newInstance()</code>), and bind to properties under the map key name before running
     * {@link #scripts}. Each value can be a script body, a {@link java.net.URL URL} to a script
     * (local or remote), or a filename relative to the project base directory.
     * Compiled scripts share the shell binding, including the Maven properties.
     *
     * @since 6.0.0
     */
    @Parameter
    protected Map<String, String> compiledScripts = new LinkedHashMap<>();

    /**
     * Whether to continue executing remaining scripts when a script fails.
     */
    @Parameter(defaultValue = "false", property = "continueExecuting")
    protected boolean continueExecuting;

    /**
     * The encoding of script files/URLs.
     *
     * @since 1.0-beta-2
     */
    @Parameter(defaultValue = "${project.build.sourceEncoding}")
    protected String sourceEncoding;

    /**
     * Flag to allow script execution to be skipped.
     *
     * @since 1.9.1
     */
    @Parameter(defaultValue = "false", property = "skipScriptExecution")
    protected boolean skipScriptExecution;

    /**
     * The timeout to use for URL connections.
     *
     * @since 4.1.0
     */
    @Parameter(defaultValue = "0", property = "urlConnectionTimeout")
    protected int urlConnectionTimeout;

    /**
     * The timeout to use for URL reading.
     *
     * @since 4.1.0
     */
    @Parameter(defaultValue = "0", property = "urlReadTimeout")
    protected int urlReadTimeout;

    /**
     * Executes this mojo.
     *
     * @throws MojoExecutionException If an unexpected problem occurs (causes a "BUILD ERROR" message to be displayed)
     * @throws MojoFailureException   If a script throws a {@link MojoFailureException} (causes a "BUILD FAILURE" message to be displayed)
     */
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        doExecute();
    }

    /**
     * Does the actual execution.
     *
     * @throws MojoExecutionException If an unexpected problem occurs (causes a "BUILD ERROR" message to be displayed)
     * @throws MojoFailureException   If a script throws a {@link MojoFailureException} (causes a "BUILD FAILURE" message to be displayed)
     */
    protected synchronized void doExecute() throws MojoExecutionException, MojoFailureException {
        if (skipScriptExecution) {
            getLog().info("Skipping script execution because ${skipScriptExecution} was set to true.");
            return;
        }

        if (scripts == null || scripts.length == 0) {
            getLog().info("No scripts specified for execution. Skipping.");
            return;
        }

        try {
            setupClassWrangler(project.getTestClasspathElements(), includeClasspath);
        } catch (MalformedURLException e) {
            throw new MojoExecutionException("Unable to add project test dependencies to classpath.", e);
        } catch (DependencyResolutionRequiredException e) {
            throw new MojoExecutionException("Test dependencies weren't resolved.", e);
        }

        Closeable shellClassLoader = null;
        try {
            logPluginClasspath();
            classWrangler.logGroovyVersion(mojoExecution.getMojoDescriptor().getGoal());

            try {
                getLog().debug("Project test classpath:\n" + project.getTestClasspathElements());
            } catch (DependencyResolutionRequiredException e) {
                getLog().debug("Unable to log project test classpath");
            }

            if (!groovyVersionSupportsAction()) {
                getLog().error("Your Groovy version (" + classWrangler.getGroovyVersionString() + ") doesn't support script execution. The minimum version of Groovy required is " + minGroovyVersion + ". Skipping script execution.");
                return;
            }

            Class<?> groovyShellClass = null;
            Object shell = null;
            try {
                // get classes we need with reflection
                groovyShellClass = classWrangler.getClass("groovy.lang.GroovyShell");

                // create a GroovyShell to run scripts in
                shell = setupShell(groovyShellClass);
                shellClassLoader = extractGroovyShellClassLoader(groovyShellClass, shell);

                configureScriptClasspath(groovyShellClass, shell);
                compileScripts(groovyShellClass, shell);

                // run the scripts
                executeScripts(groovyShellClass, shell);
            } catch (ClassNotFoundException e) {
                throw new MojoExecutionException("Unable to get a Groovy class from classpath (" + e.getMessage() + "). Do you have Groovy as a compile dependency in your project or the plugin?", e);
            } catch (InvocationTargetException e) {
                Throwable cause = unwrapInvocationTargetException(e);
                if (cause instanceof MojoExecutionException) {
                    throw (MojoExecutionException) cause;
                }
                if (cause instanceof MojoFailureException) {
                    throw (MojoFailureException) cause;
                }
                throw new MojoExecutionException("Error occurred while calling a method on a Groovy class from classpath.", cause);
            } catch (InstantiationException e) {
                throw new MojoExecutionException("Error occurred while instantiating a Groovy class from classpath.", e);
            } catch (IllegalAccessException e) {
                throw new MojoExecutionException("Unable to access a method on a Groovy class from classpath.", e);
            }
        } finally {
            cleanupExecuteClassLoaders(shellClassLoader);
        }
    }

    private Closeable extractGroovyShellClassLoader(final Class<?> groovyShellClass, final Object shell) {
        if (groovyShellClass == null || shell == null) {
            return null;
        }
        try {
            Object loader = invokeMethod(findMethod(groovyShellClass, "getClassLoader"), shell);
            return loader instanceof Closeable ? (Closeable) loader : null;
        } catch (InvocationTargetException | IllegalAccessException e) {
            getLog().warn("Unable to inspect GroovyShell classloader.", e);
            return null;
        }
    }

    private void cleanupExecuteClassLoaders(final Closeable shellClassLoader) {
        ClassWrangler wranglerToClose = classWrangler;
        classWrangler = null;
        if (wranglerToClose != null) {
            wranglerToClose.restoreContextClassLoader();
        }
        // Scripts may spawn background threads (e.g. test servers or UI drivers) that outlive execute;
        // defer closing classloaders until session end when running inside a Maven session.
        if (session != null && session.getRequest() != null) {
            SessionCleanupExecutionListener listener = getOrAttachSessionCleanupListener();
            if (wranglerToClose != null) {
                listener.register(wranglerToClose);
            }
            if (shellClassLoader != null) {
                listener.register(shellClassLoader);
            }
        } else {
            closeQuietly(shellClassLoader);
            closeQuietly(wranglerToClose);
        }
    }

    private SessionCleanupExecutionListener getOrAttachSessionCleanupListener() {
        synchronized (session) {
            MavenExecutionRequest request = session.getRequest();
            ExecutionListener existing = request.getExecutionListener();
            if (existing instanceof SessionCleanupExecutionListener) {
                return (SessionCleanupExecutionListener) existing;
            }
            SessionCleanupExecutionListener listener = new SessionCleanupExecutionListener(request, existing, getLog());
            request.setExecutionListener(listener);
            return listener;
        }
    }

    private void closeQuietly(final Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException e) {
                getLog().warn("Unable to close classloader.", e);
            }
        }
    }

    static final class SessionCleanupExecutionListener extends AbstractExecutionListener {
        private final MavenExecutionRequest request;
        private final ExecutionListener delegate;
        private final Log log;
        private final List<Closeable> closeables = new ArrayList<>();

        SessionCleanupExecutionListener(final MavenExecutionRequest request, final ExecutionListener delegate, final Log log) {
            this.request = request;
            this.delegate = delegate;
            this.log = log;
        }

        synchronized void register(final Closeable closeable) {
            closeables.add(closeable);
        }

        @Override
        public void projectDiscoveryStarted(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.projectDiscoveryStarted(event);
            }
        }

        @Override
        public void sessionStarted(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.sessionStarted(event);
            }
        }

        @Override
        public void sessionEnded(final ExecutionEvent event) {
            try {
                if (delegate != null) {
                    delegate.sessionEnded(event);
                }
            } finally {
                List<Closeable> toClose;
                synchronized (this) {
                    toClose = new ArrayList<>(closeables);
                    closeables.clear();
                }
                for (int i = toClose.size() - 1; i >= 0; i--) {
                    try {
                        toClose.get(i).close();
                    } catch (IOException e) {
                        log.warn("Unable to close classloader.", e);
                    }
                }
                if (request.getExecutionListener() == this) {
                    request.setExecutionListener(delegate);
                }
            }
        }

        @Override
        public void projectSkipped(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.projectSkipped(event);
            }
        }

        @Override
        public void projectStarted(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.projectStarted(event);
            }
        }

        @Override
        public void projectSucceeded(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.projectSucceeded(event);
            }
        }

        @Override
        public void projectFailed(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.projectFailed(event);
            }
        }

        @Override
        public void mojoSkipped(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.mojoSkipped(event);
            }
        }

        @Override
        public void mojoStarted(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.mojoStarted(event);
            }
        }

        @Override
        public void mojoSucceeded(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.mojoSucceeded(event);
            }
        }

        @Override
        public void mojoFailed(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.mojoFailed(event);
            }
        }

        @Override
        public void forkStarted(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.forkStarted(event);
            }
        }

        @Override
        public void forkSucceeded(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.forkSucceeded(event);
            }
        }

        @Override
        public void forkFailed(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.forkFailed(event);
            }
        }

        @Override
        public void forkedProjectStarted(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.forkedProjectStarted(event);
            }
        }

        @Override
        public void forkedProjectSucceeded(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.forkedProjectSucceeded(event);
            }
        }

        @Override
        public void forkedProjectFailed(final ExecutionEvent event) {
            if (delegate != null) {
                delegate.forkedProjectFailed(event);
            }
        }
    }

    /**
     * Instantiates a new groovy.lang.GroovyShell object.
     *
     * @param groovyShellClass the groovy.lang.GroovyShell class
     * @return a new groovy.lang.GroovyShell object
     * @throws InvocationTargetException when a reflection invocation needed for shell configuration cannot be completed
     * @throws IllegalAccessException    when a method needed for shell configuration cannot be accessed
     * @throws InstantiationException    when a class needed for shell configuration cannot be instantiated
     * @throws ClassNotFoundException    when a class needed for shell configuration cannot be found
     */
    protected Object setupShell(final Class<?> groovyShellClass) throws InvocationTargetException, IllegalAccessException, InstantiationException, ClassNotFoundException {
        Object shell;
        if (sourceEncoding != null) {
            Class<?> compilerConfigurationClass = classWrangler.getClass("org.codehaus.groovy.control.CompilerConfiguration");
            Object compilerConfiguration = invokeConstructor(findConstructor(compilerConfigurationClass));
            invokeMethod(findMethod(compilerConfigurationClass, "setSourceEncoding", String.class), compilerConfiguration, sourceEncoding);
            shell = invokeConstructor(findConstructor(groovyShellClass, ClassLoader.class, compilerConfigurationClass), classWrangler.getClassLoader(), compilerConfiguration);
        } else {
            shell = invokeConstructor(findConstructor(groovyShellClass, ClassLoader.class), classWrangler.getClassLoader());
        }
        initializeProperties();
        Method setProperty = findMethod(groovyShellClass, "setProperty", String.class, Object.class);
        if (bindPropertiesToSeparateVariables) {
            for (Object k : properties.keySet()) {
                invokeMethod(setProperty, shell, k, properties.get(k));
            }
        } else {
            if (groovyOlderThan(GROOVY_4_0_0_RC1)) {
                invokeMethod(setProperty, shell, "properties", properties);
            } else {
                throw new IllegalArgumentException("properties is a read-only property in Groovy " + GROOVY_4_0_0_RC1 + " and later.");
            }
        }

        return shell;
    }

    /**
     * Adds configured {@link #scriptClasspath} entries to the {@code GroovyShell}'s classloader.
     *
     * @param groovyShellClass the groovy.lang.GroovyShell class
     * @param shell            a groovy.lang.GroovyShell object
     * @throws InvocationTargetException when a reflection invocation needed for classpath setup cannot be completed
     * @throws IllegalAccessException    when a method needed for classpath setup cannot be accessed
     * @throws MojoExecutionException    when a classpath entry is missing or cannot be loaded
     */
    protected void configureScriptClasspath(final Class<?> groovyShellClass, final Object shell) throws InvocationTargetException, IllegalAccessException, MojoExecutionException {
        if (scriptClasspath == null || scriptClasspath.length == 0) {
            return;
        }

        List<URL> classpathUrls = new ArrayList<>();
        List<File> sourceFiles = new ArrayList<>();
        List<URL> sourceUrls = new ArrayList<>();

        for (String entry : scriptClasspath) {
            if (entry == null || entry.trim().isEmpty()) {
                continue;
            }
            classifyScriptClasspathEntry(entry.trim(), classpathUrls, sourceFiles, sourceUrls);
        }

        Object groovyClassLoader = invokeMethod(findMethod(groovyShellClass, "getClassLoader"), shell);
        Class<?> groovyClassLoaderClass = groovyClassLoader.getClass();

        if (!classpathUrls.isEmpty()) {
            Method addUrl = findMethod(groovyClassLoaderClass, "addURL", URL.class);
            for (URL url : classpathUrls) {
                getLog().debug("Adding " + url + " to script classpath.");
                invokeMethod(addUrl, groovyClassLoader, url);
            }
        }

        if (!sourceFiles.isEmpty()) {
            Method parseClassFile = findMethod(groovyClassLoaderClass, "parseClass", File.class);
            for (File file : sourceFiles) {
                try {
                    getLog().debug("Parsing Groovy source " + file.getCanonicalPath() + " onto script classpath.");
                } catch (IOException e) {
                    getLog().debug("Parsing Groovy source " + file.getPath() + " onto script classpath.");
                }
                invokeMethod(parseClassFile, groovyClassLoader, file);
            }
        }

        for (URL url : sourceUrls) {
            try {
                URLConnection connection = openUrlConnection(url);
                getLog().debug("Parsing Groovy source from " + connection.getURL() + " onto script classpath.");
                parseSourceFromUrl(groovyClassLoaderClass, groovyClassLoader, connection, sourceNameFromUrl(connection.getURL()));
            } catch (IOException e) {
                throw new MojoExecutionException("Unable to load Groovy source from URL: " + url, e);
            }
        }
    }

    private void classifyScriptClasspathEntry(final String entry, final List<URL> classpathUrls, final List<File> sourceFiles, final List<URL> sourceUrls) throws MojoExecutionException {
        try {
            URL url = new URL(entry);
            if ("file".equalsIgnoreCase(url.getProtocol())) {
                File file = fileFromUrl(url);
                classifyLocalScriptClasspathFile(file, entry, classpathUrls, sourceFiles);
            } else if (isClasspathUrl(url)) {
                classpathUrls.add(url);
            } else {
                sourceUrls.add(url);
            }
        } catch (MalformedURLException e) {
            File file = resolveLocalFile(entry);
            classifyLocalScriptClasspathFile(file, entry, classpathUrls, sourceFiles);
        }
    }

    private void classifyLocalScriptClasspathFile(final File file, final String originalEntry, final List<URL> classpathUrls, final List<File> sourceFiles) throws MojoExecutionException {
        if (!file.exists()) {
            throw new MojoExecutionException("Additional script classpath entry does not exist: " + originalEntry);
        }
        if (file.isDirectory() || isArchiveName(file.getName())) {
            try {
                classpathUrls.add(file.toURI().toURL());
            } catch (MalformedURLException e) {
                throw new MojoExecutionException("Unable to convert script classpath entry to URL: " + originalEntry, e);
            }
        } else if (file.isFile()) {
            sourceFiles.add(file);
        } else {
            throw new MojoExecutionException("Additional script classpath entry is neither a file nor a directory: " + originalEntry);
        }
    }

    private File resolveLocalFile(final String entry) {
        File file = new File(entry);
        if (!file.isAbsolute() && project != null && project.getBasedir() != null) {
            return new File(project.getBasedir(), entry);
        }
        return file;
    }

    private static File fileFromUrl(final URL url) {
        try {
            return new File(url.toURI());
        } catch (URISyntaxException | IllegalArgumentException e) {
            String path = url.getPath();
            if (path.length() >= 3 && path.charAt(0) == '/' && path.charAt(2) == ':') {
                path = path.substring(1);
            }
            return new File(path);
        }
    }

    private static boolean isClasspathUrl(final URL url) {
        String path = url.getPath();
        return path != null && (path.endsWith("/") || isArchiveName(path));
    }

    private static boolean isArchiveName(final String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jar") || lower.endsWith(".zip");
    }

    private static String sourceNameFromUrl(final URL url) {
        String path = url.getPath();
        if (path != null) {
            int lastSlash = path.lastIndexOf('/');
            String name = lastSlash >= 0 ? path.substring(lastSlash + 1) : path;
            if (!name.isEmpty()) {
                return name;
            }
        }
        return url.toString();
    }

    private Class<?> parseSourceFromUrl(final Class<?> groovyClassLoaderClass, final Object groovyClassLoader,
                                        final URLConnection urlConnection, final String sourceName) throws IOException, InvocationTargetException, IllegalAccessException {
        if (groovyAtLeast(GROOVY_1_7_0)) {
            Method parseClassWithReader = findMethod(groovyClassLoaderClass, "parseClass", Reader.class, String.class);
            BufferedReader reader = null;
            try {
                if (sourceEncoding != null) {
                    reader = new BufferedReader(new InputStreamReader(urlConnection.getInputStream(), sourceEncoding));
                } else {
                    reader = new BufferedReader(new InputStreamReader(urlConnection.getInputStream()));
                }
                return (Class<?>) invokeMethod(parseClassWithReader, groovyClassLoader, reader, sourceName);
            } finally {
                FileUtils.closeQuietly(reader);
            }
        } else {
            Method parseClassWithStream = findMethod(groovyClassLoaderClass, "parseClass", InputStream.class, String.class);
            InputStream inputStream = null;
            try {
                if (sourceEncoding != null) {
                    getLog().warn("Source encoding does not apply to Groovy versions previous to 1.7.0, ignoring.");
                }
                inputStream = urlConnection.getInputStream();
                return (Class<?>) invokeMethod(parseClassWithStream, groovyClassLoader, inputStream, sourceName);
            } finally {
                FileUtils.closeQuietly(inputStream);
            }
        }
    }

    /**
     * Compiles configured scripts using the shell's GroovyClassLoader, instantiates them, and binds them to properties.
     *
     * @param groovyShellClass the groovy.lang.GroovyShell class
     * @param shell            a groovy.lang.GroovyShell object
     * @throws ClassNotFoundException    when a Groovy class needed for compilation cannot be found
     * @throws InvocationTargetException when a reflection invocation needed for script compilation cannot be completed
     * @throws IllegalAccessException    when a method needed for script compilation cannot be accessed
     * @throws InstantiationException    when a compiled script class cannot be instantiated
     * @throws MojoExecutionException    when an exception occurred during script compilation (causes a "BUILD ERROR" message to be displayed)
     */
    protected void compileScripts(final Class<?> groovyShellClass, final Object shell) throws ClassNotFoundException, InvocationTargetException, IllegalAccessException, InstantiationException, MojoExecutionException {
        if (compiledScripts == null || compiledScripts.isEmpty()) {
            return;
        }

        Class<?> scriptClass = classWrangler.getClass("groovy.lang.Script");
        Class<?> bindingClass = classWrangler.getClass("groovy.lang.Binding");
        Object groovyClassLoader = invokeMethod(findMethod(groovyShellClass, "getClassLoader"), shell);
        Class<?> groovyClassLoaderClass = groovyClassLoader.getClass();
        Object shellBinding = invokeMethod(findMethod(groovyShellClass, "getContext"), shell);
        Method setBinding = findMethod(scriptClass, "setBinding", bindingClass);
        Method setProperty = findMethod(groovyShellClass, "setProperty", String.class, Object.class);

        for (Map.Entry<String, String> entry : compiledScripts.entrySet()) {
            String name = entry.getKey();
            String script = entry.getValue();
            if (name == null || name.trim().isEmpty()) {
                throw new MojoExecutionException("Compiled script binding name must not be blank.");
            }
            if (script == null) {
                throw new MojoExecutionException("Compiled script for binding '" + name + "' must not be null.");
            }
            try {
                Class<?> parsedClass = parseScript(groovyClassLoaderClass, groovyClassLoader, name, script);
                Object instance = invokeConstructor(findConstructor(parsedClass));
                if (scriptClass.isAssignableFrom(parsedClass)) {
                    invokeMethod(setBinding, instance, shellBinding);
                }
                properties.put(name, instance);
                if (bindPropertiesToSeparateVariables) {
                    invokeMethod(setProperty, shell, name, instance);
                }
            } catch (IOException ioe) {
                if (continueExecuting) {
                    getLog().error("An Exception occurred while compiling script '" + name + "'. Continuing to execute remaining scripts.", ioe);
                } else {
                    throw new MojoExecutionException("An Exception occurred while compiling script '" + name + "'.", ioe);
                }
            }
        }
    }

    /**
     * Parses a Groovy script (from a URL, file path, or inline script body) into a {@link Class}.
     *
     * @param groovyClassLoaderClass the groovy.lang.GroovyClassLoader class
     * @param groovyClassLoader      a groovy.lang.GroovyClassLoader object
     * @param name                   the binding name for the script
     * @param script                 the script URL, file path, or inline body
     * @return the compiled {@link Class}
     * @throws IOException               when the script cannot be read
     * @throws InvocationTargetException when a reflection invocation needed for script compilation cannot be completed
     * @throws IllegalAccessException    when a method needed for script compilation cannot be accessed
     */
    protected Class<?> parseScript(final Class<?> groovyClassLoaderClass, final Object groovyClassLoader, final String name, final String script) throws IOException, InvocationTargetException, IllegalAccessException {
        try {
            URLConnection connection = openUrlConnection(new URL(script));
            getLog().info("Compiling Groovy script from " + connection.getURL() + " as '" + name + "'.");
            return parseSourceFromUrl(groovyClassLoaderClass, groovyClassLoader, connection, name + ".groovy");
        } catch (MalformedURLException e) {
            File scriptFile = resolveLocalFile(script);
            if (scriptFile.isFile()) {
                getLog().info("Compiling Groovy script from " + scriptFile.getCanonicalPath() + " as '" + name + "'.");
                Method parseClassFile = findMethod(groovyClassLoaderClass, "parseClass", File.class);
                return (Class<?>) invokeMethod(parseClassFile, groovyClassLoader, scriptFile);
            } else {
                getLog().info("Compiling inline Groovy script as '" + name + "'.");
                Method parseClassString = findMethod(groovyClassLoaderClass, "parseClass", String.class, String.class);
                return (Class<?>) invokeMethod(parseClassString, groovyClassLoader, script, name + ".groovy");
            }
        }
    }

    /**
     * Executes the configured scripts.
     *
     * @param groovyShellClass the groovy.lang.GroovyShell class
     * @param shell            a groovy.lag.GroovyShell object
     * @throws InvocationTargetException when a reflection invocation needed for script execution cannot be completed
     * @throws IllegalAccessException    when a method needed for script execution cannot be accessed
     * @throws MojoExecutionException    when an exception occurred during script execution (causes a "BUILD ERROR" message to be displayed)
     */
    protected void executeScripts(final Class<?> groovyShellClass, final Object shell) throws InvocationTargetException, IllegalAccessException, MojoExecutionException {
        int scriptNum = 1;
        for (String script : scripts) {
            try {
                // TODO: try as file first, then as URL?
                try {
                    // it's a URL to a script
                    executeScriptFromUrl(groovyShellClass, shell, script);
                } catch (MalformedURLException e) {
                    // it's not a URL to a script, try as a filename
                    File scriptFile = new File(script);
                    if (scriptFile.isFile()) {
                        getLog().info("Running Groovy script from " + scriptFile.getCanonicalPath() + ".");
                        Method evaluateFile = findMethod(groovyShellClass, "evaluate", File.class);
                        invokeMethod(evaluateFile, shell, scriptFile);
                    } else {
                        // it's neither a filename or URL, treat as a script body
                        Method evaluateString = findMethod(groovyShellClass, "evaluate", String.class);
                        invokeMethod(evaluateString, shell, script);
                    }
                }
            } catch (IOException ioe) {
                if (continueExecuting) {
                    getLog().error("An Exception occurred while executing script " + scriptNum + ". Continuing to execute remaining scripts.", ioe);
                } else {
                    throw new MojoExecutionException("An Exception occurred while executing script " + scriptNum + ".", ioe);
                }
            }
            scriptNum++;
        }
    }

    /**
     * Executes a script at a URL location.
     *
     * @param groovyShellClass the GroovyShell class
     * @param shell            a groovy.lag.GroovyShell object
     * @param script           the script URL to execute
     * @throws IOException               when the stream can't be opened on the URL
     * @throws InvocationTargetException when a reflection invocation needed for script execution cannot be completed
     * @throws IllegalAccessException    when a method needed for script execution cannot be accessed
     */
    protected void executeScriptFromUrl(Class<?> groovyShellClass, Object shell, String script) throws IOException, InvocationTargetException, IllegalAccessException {
        URLConnection urlConnection = openUrlConnection(new URL(script));
        getLog().info("Running Groovy script from " + urlConnection.getURL() + ".");
        if (groovyAtLeast(GROOVY_1_7_0)) {
            Method evaluateUrlWithReader = findMethod(groovyShellClass, "evaluate", Reader.class);
            BufferedReader reader = null;
            try {
                if (sourceEncoding != null) {
                    reader = new BufferedReader(new InputStreamReader(urlConnection.getInputStream(), sourceEncoding));
                } else {
                    reader = new BufferedReader(new InputStreamReader(urlConnection.getInputStream()));
                }
                invokeMethod(evaluateUrlWithReader, shell, reader);
            } finally {
                FileUtils.closeQuietly(reader);
            }
        } else {
            Method evaluateUrlWithStream = findMethod(groovyShellClass, "evaluate", InputStream.class);
            InputStream inputStream = null;
            try {
                if (sourceEncoding != null) {
                    getLog().warn("Source encoding does not apply to Groovy versions previous to 1.7.0, ignoring.");
                }
                inputStream = urlConnection.getInputStream();
                invokeMethod(evaluateUrlWithStream, shell, urlConnection.getInputStream());
            } finally {
                FileUtils.closeQuietly(inputStream);
            }
        }
    }

    private URLConnection openUrlConnection(final URL url) throws IOException {
        URLConnection urlConnection = url.openConnection();
        if (urlConnectionTimeout > 0) {
            urlConnection.setConnectTimeout(urlConnectionTimeout);
        }
        if (urlReadTimeout > 0) {
            urlConnection.setReadTimeout(urlReadTimeout);
        }
        return urlConnection;
    }

}
