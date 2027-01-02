package org.codehaus.gmavenplus.mojo;

import org.apache.maven.project.MavenProject;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the ConsoleMojo class.
 *
 * @author Keegan Witt
 */
public class ConsoleMojoTest {

    private ConsoleMojo consoleMojo;

    @Mock
    private ClassWrangler classWrangler;

    @Mock
    private MavenProject project;

    @Before
    public void setup() throws Exception {
        MockitoAnnotations.openMocks(this);
        consoleMojo = spy(new ConsoleMojo());
        consoleMojo.classWrangler = classWrangler;
        consoleMojo.project = project;
        consoleMojo.bindPropertiesToSeparateVariables = true;
        when(project.getProperties()).thenReturn(new Properties());
        doReturn(TestShell.class).when(classWrangler).getClass("groovy.lang.GroovyShell");
    }

    @Test
    public void testInitializePropertiesDefersAntCreation() {
        consoleMojo.initializeProperties();

        assertFalse(consoleMojo.properties.containsKey("ant"));
        verify(consoleMojo, never()).createAntBuilder();
    }

    @Test
    public void testBindAntBuilderSeparateVariables() throws Exception {
        Object expectedAnt = new Object();
        doReturn(expectedAnt).when(consoleMojo).createAntBuilder();
        TestConsole console = new TestConsole();

        consoleMojo.bindAntBuilder(TestConsole.class, TestBinding.class, console);

        assertSame(expectedAnt, consoleMojo.properties.get("ant"));
        assertSame(expectedAnt, console.shell.binding.variables.get("ant"));
    }

    @Test
    public void testBindAntBuilderPropertiesMapOnly() throws Exception {
        consoleMojo.bindPropertiesToSeparateVariables = false;
        Object expectedAnt = new Object();
        doReturn(expectedAnt).when(consoleMojo).createAntBuilder();
        TestConsole console = new TestConsole();

        consoleMojo.bindAntBuilder(TestConsole.class, TestBinding.class, console);

        assertSame(expectedAnt, consoleMojo.properties.get("ant"));
        assertNull(console.shell.binding.variables.get("ant"));
    }

    @Test
    public void testBindAntBuilderSkipsWhenAntBuilderUnavailable() throws Exception {
        doReturn(null).when(consoleMojo).createAntBuilder();
        TestConsole console = new TestConsole();

        consoleMojo.bindAntBuilder(TestConsole.class, TestBinding.class, console);

        assertFalse(consoleMojo.properties.containsKey("ant"));
        assertFalse(console.shell.binding.variables.containsKey("ant"));
    }

    @Test
    public void testBindAntBuilderPreservesUserProvidedAntProperty() throws Exception {
        consoleMojo.properties.put("ant", "customAnt");
        TestConsole console = new TestConsole();

        consoleMojo.bindAntBuilder(TestConsole.class, TestBinding.class, console);

        assertEquals("customAnt", consoleMojo.properties.get("ant"));
        verify(consoleMojo, never()).createAntBuilder();
        assertFalse(console.shell.binding.variables.containsKey("ant"));
    }

    public static class TestConsole {
        public TestShell shell = new TestShell();
    }

    public static class TestShell {
        public TestBinding binding = new TestBinding();

        public TestBinding getContext() {
            return binding;
        }
    }

    public static class TestBinding {
        public Map<String, Object> variables = new HashMap<>();

        public void setVariable(String name, Object value) {
            variables.put(name, value);
        }
    }

}
