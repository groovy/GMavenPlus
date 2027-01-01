import java.util.concurrent.TimeUnit

boolean isWindows = System.getProperty('os.name').toLowerCase(Locale.ROOT).contains('win')
String mavenHome = System.getProperty('maven.home')
String mvnExecutable = mavenHome
        ? new File(mavenHome, isWindows ? 'bin/mvn.cmd' : 'bin/mvn').absolutePath
        : (isWindows ? 'mvn.cmd' : 'mvn')

File targetDir = new File(basedir, 'target')
targetDir.mkdirs()
File proof = new File(targetDir, 'shell-proof.txt')
String proofPath = proof.absolutePath.replace('\\', '/')

List<String> command = [
        mvnExecutable,
        '--batch-mode',
        "-Dmaven.repo.local=${localRepositoryPath.absolutePath}",
        '-Dmaven.plugin.validation=verbose',
        'gplus:shell'
]

ProcessBuilder pb = new ProcessBuilder(command)
pb.directory(basedir)
pb.redirectErrorStream(true)
Process process = pb.start()

StringBuilder output = new StringBuilder()
Thread reader = new Thread({
    process.inputStream.withReader('UTF-8') { r ->
        String line
        while ((line = r.readLine()) != null) {
            output.append(line).append(System.lineSeparator())
        }
    }
}, 'shell-it-output-reader')
reader.daemon = true
reader.start()

process.outputStream.withWriter('UTF-8') { w ->
    w.write("new File('${proofPath}').text = project.artifactId + ':' + (ant != null)\n")
    w.flush()
}

boolean finished = process.waitFor(45, TimeUnit.SECONDS)
if (!finished) {
    process.destroyForcibly()
    throw new AssertionError("gplus:shell timed out.\nOutput:\n${output}")
}
reader.join(5_000L)

assert process.exitValue() == 0 : "gplus:shell exited with ${process.exitValue()}.\nOutput:\n${output}"
assert proof.isFile() : "Expected shell proof file at ${proof}.\nOutput:\n${output}"
assert proof.text == 'gmavenplus-plugin-it-shell-default:true' : "Unexpected shell proof content: ${proof.text}.\nOutput:\n${output}"
return true
