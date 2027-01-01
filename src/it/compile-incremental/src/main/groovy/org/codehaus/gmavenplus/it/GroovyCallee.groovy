package org.codehaus.gmavenplus.it

class GroovyCallee {

    String greet(JavaCaller caller) {
        'groovy-' + caller.version()
    }

}
