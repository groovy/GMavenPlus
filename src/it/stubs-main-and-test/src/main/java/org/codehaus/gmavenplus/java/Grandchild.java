package org.codehaus.gmavenplus;

import org.codehaus.gmavenplus.groovy.Child;
import org.codehaus.gmavenplus.groovy.CustomExtensionHelper;


public class Grandchild extends Child {

    public String yetAnotherMethod() {
        return someMethod();
    }

    public String customExtensionMethod() {
        return new CustomExtensionHelper().greeting();
    }

}
