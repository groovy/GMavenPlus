if (java.awt.GraphicsEnvironment.isHeadless()) {
    if (Boolean.getBoolean('requireGuiTests')) {
        throw new IllegalStateException('Headless environment detected while requireGuiTests=true')
    }
    println 'Skipping console-default IT in headless environment'
    return false
}
return true
