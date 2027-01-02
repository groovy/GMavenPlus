def failure = new File(basedir, 'build.log').readLines().find { it.contains('Failed to execute goal') }
assert failure != null
assert failure.contains('Missing release tag')
assert !failure.contains('InvocationTargetException')
return true
