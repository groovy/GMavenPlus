File proof = new File(basedir, 'target/console-proof.txt')
assert proof.isFile() : "Expected console proof file at ${proof}"
assert proof.text == 'gmavenplus-plugin-it-console-default:true' : "Unexpected console proof content: ${proof.text}"
return true
