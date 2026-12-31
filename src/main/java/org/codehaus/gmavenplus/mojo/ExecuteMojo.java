package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.FileUtils;
import org.codehaus.gmavenplus.util.NoExitSecurityManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.util.LinkedHashMap;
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
     * Groovy scripts to compile (using <code>GroovyClassLoader.parseClass()</code>), instantiate
     * (using <code>newInstance()</code>), and bind to properties under the map key name before running
     * {@link #scripts}. Each value can be a script body, a {@link java.net.URL URL} to a script
     * (local or remote), or a filename.
     *
     * @since 5.2.0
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
     */
    @Override
    public void execute() throws MojoExecutionException {
        doExecute();
    }

    /**
     * Does the actual execution.
     *
     * @throws MojoExecutionException If an unexpected problem occurs (causes a "BUILD ERROR" message to be displayed)
     */
    protected synchronized void doExecute() throws MojoExecutionException {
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

        final SecurityManager defaultSecurityManager = System.getSecurityManager();
        try {
            if (!allowSystemExits) {
                getLog().warn("JEP 411 deprecated Security Manager in Java 17 for removal. Therefore `allowSystemExits` is also deprecated for removal.");
                try {
                    System.setSecurityManager(new NoExitSecurityManager());
                } catch (UnsupportedOperationException e) {
                    getLog().warn("Attempted to use Security Manager in a JVM where it's disabled by default. You might try `-Djava.security.manager=allow` to override this.");
                }
            }

            // get classes we need with reflection
            Class<?> groovyShellClass = classWrangler.getClass("groovy.lang.GroovyShell");

            // create a GroovyShell to run scripts in
            Object shell = setupShell(groovyShellClass);

            // compile and bind configured scripts
            compileScripts(groovyShellClass, shell);

            // run the scripts
            executeScripts(groovyShellClass, shell);
        } catch (ClassNotFoundException e) {
            throw new MojoExecutionException("Unable to get a Groovy class from classpath (" + e.getMessage() + "). Do you have Groovy as a compile dependency in your project or the plugin?", e);
        } catch (InvocationTargetException e) {
            throw new MojoExecutionException("Error occurred while calling a method on a Groovy class from classpath.", e);
        } catch (InstantiationException e) {
            throw new MojoExecutionException("Error occurred while instantiating a Groovy class from classpath.", e);
        } catch (IllegalAccessException e) {
            throw new MojoExecutionException("Unable to access a method on a Groovy class from classpath.", e);
        } finally {
            if (!allowSystemExits) {
                try {
                    System.setSecurityManager(defaultSecurityManager);
                } catch (UnsupportedOperationException e) {
                    getLog().warn("Attempted to use Security Manager in a JVM where it's disabled by default. You might try `-Djava.security.manager=allow` to override this.");
                }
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

        Class<?> groovyClassLoaderClass = classWrangler.getClass("groovy.lang.GroovyClassLoader");
        Class<?> scriptClass = classWrangler.getClass("groovy.lang.Script");
        Class<?> bindingClass = classWrangler.getClass("groovy.lang.Binding");
        Object groovyClassLoader = invokeMethod(findMethod(groovyShellClass, "getClassLoader"), shell);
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
            return parseScriptFromUrl(groovyClassLoaderClass, groovyClassLoader, name, script);
        } catch (MalformedURLException e) {
            File scriptFile = new File(script);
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
     * Parses a Groovy script at a URL location into a {@link Class}.
     *
     * @param groovyClassLoaderClass the groovy.lang.GroovyClassLoader class
     * @param groovyClassLoader      a groovy.lang.GroovyClassLoader object
     * @param name                   the binding name for the script
     * @param script                 the script URL to compile
     * @return the compiled {@link Class}
     * @throws IOException               when the stream can't be opened on the URL
     * @throws InvocationTargetException when a reflection invocation needed for script compilation cannot be completed
     * @throws IllegalAccessException    when a method needed for script compilation cannot be accessed
     */
    protected Class<?> parseScriptFromUrl(final Class<?> groovyClassLoaderClass, final Object groovyClassLoader, final String name, final String script) throws IOException, InvocationTargetException, IllegalAccessException {
        URLConnection urlConnection = openUrlConnection(script);
        getLog().info("Compiling Groovy script from " + urlConnection.getURL() + " as '" + name + "'.");
        String fileName = name + ".groovy";
        if (groovyAtLeast(GROOVY_1_7_0)) {
            Method parseClassWithReader = findMethod(groovyClassLoaderClass, "parseClass", Reader.class, String.class);
            BufferedReader reader = null;
            try {
                if (sourceEncoding != null) {
                    reader = new BufferedReader(new InputStreamReader(urlConnection.getInputStream(), sourceEncoding));
                } else {
                    reader = new BufferedReader(new InputStreamReader(urlConnection.getInputStream()));
                }
                return (Class<?>) invokeMethod(parseClassWithReader, groovyClassLoader, reader, fileName);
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
                return (Class<?>) invokeMethod(parseClassWithStream, groovyClassLoader, inputStream, fileName);
            } finally {
                FileUtils.closeQuietly(inputStream);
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
        URLConnection urlConnection = openUrlConnection(script);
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

    /**
     * Opens a URL connection with configured connection and read timeouts.
     *
     * @param script the URL string to open
     * @return the configured {@link URLConnection}
     * @throws IOException when the URL is malformed or the connection cannot be opened
     */
    protected URLConnection openUrlConnection(final String script) throws IOException {
        URLConnection urlConnection = new URL(script).openConnection();
        if (urlConnectionTimeout > 0) {
            urlConnection.setConnectTimeout(urlConnectionTimeout);
        }
        if (urlReadTimeout > 0) {
            urlConnection.setReadTimeout(urlReadTimeout);
        }
        return urlConnection;
    }

}
