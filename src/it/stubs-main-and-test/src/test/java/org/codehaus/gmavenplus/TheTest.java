package org.codehaus.gmavenplus;

import org.codehaus.gmavenplus.groovy.*;
import org.codehaus.gmavenplus.java.*;
import org.junit.Assert;
import org.junit.Test;

import java.io.File;


public class TheTest {

    @Test
    public void testYetAnotherMethod() {
        Grandchild grandchild = new Grandchild();
        Assert.assertEquals("Hello, world.", grandchild.yetAnotherMethod());
        Assert.assertEquals("Hello from custom extension.", grandchild.customExtensionMethod());
        File customStub = new File("target/generated-sources/groovy-stubs/main/org/codehaus/gmavenplus/groovy/CustomExtensionHelper.java");
        Assert.assertTrue("Expected stub for custom extension Groovy source", customStub.isFile());
    }

}
