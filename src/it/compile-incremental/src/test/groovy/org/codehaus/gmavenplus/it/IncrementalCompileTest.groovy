package org.codehaus.gmavenplus.it

import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertFalse
import static org.junit.Assert.assertTrue

class IncrementalCompileTest {

    @Test
    void testIncrementalLifecycleStep() {
        File projectDir = new File(System.getProperty('basedir', '.'))
        File classesDir = new File(projectDir, 'target/classes/org/codehaus/gmavenplus/it')
        File testClassesDir = new File(projectDir, 'target/test-classes/org/codehaus/gmavenplus/it')
        File stubsDir = new File(projectDir, 'target/generated-sources/groovy-stubs/main/org/codehaus/gmavenplus/it')
        File snapshotFile = new File(projectDir, 'target/step1-timestamps.properties')

        String expectedVersion = System.getProperty('expectedJavaVersion', 'v1')
        String step = System.getProperty('invocationStep', '1')
        assertEquals('groovy-' + expectedVersion, new JavaCaller().callGroovy())

        File javaCallerClass = new File(classesDir, 'JavaCaller.class')
        File groovyCalleeClass = new File(classesDir, 'GroovyCallee.class')
        File initialClass = new File(classesDir, 'InitialCustomType.class')
        File renamedClass = new File(classesDir, 'RenamedCustomType.class')
        File testClass = new File(testClassesDir, 'IncrementalCompileTest.class')
        File initialStub = new File(stubsDir, 'InitialCustomType.java')
        File renamedStub = new File(stubsDir, 'RenamedCustomType.java')

        if (step == '1') {
            assertTrue(initialClass.isFile())
            assertTrue(initialStub.isFile())
            assertEquals(0L, initialStub.lastModified())
            Properties props = new Properties()
            props.setProperty('javaCaller', Long.toString(javaCallerClass.lastModified()))
            props.setProperty('groovyCallee', Long.toString(groovyCalleeClass.lastModified()))
            props.setProperty('initialCustom', Long.toString(initialClass.lastModified()))
            props.setProperty('testClass', Long.toString(testClass.lastModified()))
            snapshotFile.withOutputStream { out -> props.store(out, null) }
        } else if (step == '2') {
            Properties props = new Properties()
            snapshotFile.withInputStream { input -> props.load(input) }
            assertEquals(Long.parseLong(props.getProperty('javaCaller')), javaCallerClass.lastModified())
            assertEquals(Long.parseLong(props.getProperty('groovyCallee')), groovyCalleeClass.lastModified())
            assertEquals(Long.parseLong(props.getProperty('initialCustom')), initialClass.lastModified())
            assertEquals(Long.parseLong(props.getProperty('testClass')), testClass.lastModified())
        } else if (step == '3') {
            Properties props = new Properties()
            snapshotFile.withInputStream { input -> props.load(input) }
            assertTrue(javaCallerClass.lastModified() > Long.parseLong(props.getProperty('javaCaller')))
            assertTrue(groovyCalleeClass.lastModified() > Long.parseLong(props.getProperty('groovyCallee')))
            assertTrue(testClass.lastModified() > Long.parseLong(props.getProperty('testClass')))
        } else if (step == '4') {
            assertFalse(initialClass.exists())
            assertFalse(initialStub.exists())
            assertTrue(renamedClass.isFile())
            assertTrue(renamedStub.isFile())
            assertEquals(0L, renamedStub.lastModified())
            Object renamedInstance = Class.forName('org.codehaus.gmavenplus.it.RenamedCustomType').getDeclaredConstructor().newInstance()
            assertEquals('custom', renamedInstance.label())
        }
    }

}
