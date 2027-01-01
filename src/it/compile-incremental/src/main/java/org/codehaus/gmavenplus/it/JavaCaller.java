package org.codehaus.gmavenplus.it;

public class JavaCaller {

    public String version() {
        return "v1";
    }

    public String callGroovy() {
        return new GroovyCallee().greet(this);
    }

}
