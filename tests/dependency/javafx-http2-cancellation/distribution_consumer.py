#!/usr/bin/env python3
"""Independent Gradle and Maven resolution/compilation of all six adopted modules."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

import fallback_repository as fx
from probe_runner import need


def prepare(output, classifier):
    need(not output.exists(), "Use a new consumer directory")
    output.mkdir(parents=True)
    (output / "settings.gradle").write_text("rootProject.name = 'independent-openjfx-consumer'\n")
    (output / "build.gradle").write_text('''plugins { id 'java' }
repositories { maven { url = providers.gradleProperty('javafxRepository').get(); metadataSources { mavenPom(); ignoreGradleMetadataRedirection() } } }
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group != 'io.github.apdelrahman1911.nativecmpkit.openjfx' || requested.version != '21.0.13.1-nativecmpkit.1') {
            throw new GradleException('Unexpected JavaFX distribution: ' + requested)
        }
    }
}
['base','graphics','controls','media','web','swing'].each {
    dependencies.add('implementation', "io.github.apdelrahman1911.nativecmpkit.openjfx:javafx-${it}:21.0.13.1-nativecmpkit.1:" + providers.gradleProperty('javafxClassifier').get())
}
tasks.register('resolved') {
    dependsOn 'classes'
    doLast { file('resolved.txt').text = configurations.runtimeClasspath.files.collect { it.absolutePath }.sort().join('\\n') }
}
''')
    source = output / "src/main/java/Consumer.java"
    source.parent.mkdir(parents=True)
    source.write_text('''public final class Consumer {
    public static final Class<?>[] API = { javafx.beans.Observable.class, javafx.application.Platform.class,
        javafx.scene.control.Control.class, javafx.scene.media.Media.class, javafx.scene.web.WebEngine.class,
        javafx.embed.swing.JFXPanel.class };
}
''')
    metadata = ET.Element("verification-metadata", xmlns="https://schema.gradle.org/dependency-verification")
    configuration = ET.SubElement(metadata, "configuration")
    ET.SubElement(configuration, "verify-metadata").text = "true"
    ET.SubElement(configuration, "verify-signatures").text = "false"
    components = ET.SubElement(metadata, "components")
    expected = fx.pins(classifier)
    for module in fx.CONSUMER_MODULES:
        component = ET.SubElement(components, "component", group=fx.GROUP, name="javafx-" + module, version=fx.VERSION)
        for suffix in (".pom", ".jar", f"-{classifier}.jar"):
            relative = fx.maven_path(module, suffix)
            artifact = ET.SubElement(component, "artifact", name=Path(relative).name)
            ET.SubElement(artifact, "sha256", value=expected[relative])
    (output / "gradle").mkdir()
    ET.ElementTree(metadata).write(output / "gradle/verification-metadata.xml", encoding="utf-8", xml_declaration=True)
    # Repository is supplied as a property, never baked-in developer paths.
    dependencies = ''.join(f'<dependency><groupId>{fx.GROUP}</groupId><artifactId>javafx-{m}</artifactId><version>{fx.VERSION}</version><classifier>{classifier}</classifier></dependency>' for m in fx.CONSUMER_MODULES)
    (output / "pom.xml").write_text(f'''<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion>
<groupId>nativecmpkit.verification</groupId><artifactId>openjfx-consumer</artifactId><version>1</version>
<properties><maven.compiler.release>17</maven.compiler.release></properties>
<repositories><repository><id>adopted-openjfx</id><url>${{javafxRepository}}</url></repository></repositories>
<dependencies>{dependencies}</dependencies><build><plugins><plugin><groupId>org.apache.maven.plugins</groupId><artifactId>maven-compiler-plugin</artifactId><version>3.14.1</version></plugin></plugins></build></project>\n''')


def verify_classpath(output, classifier):
    paths = (output / "resolved.txt").read_text().strip().splitlines()
    expected = {Path(name).name: digest for name, digest in fx.pins(classifier).items() if name.endswith(".jar")}
    required = {Path(fx.maven_path(module, f"-{classifier}.jar")).name for module in fx.CONSUMER_MODULES}
    need(paths and len(paths) == len(set(paths)), "Empty or duplicate consumer classpath")
    observed = {Path(path).name for path in paths}
    need(len(observed) == len(paths) and required <= observed <= expected.keys(), "Stock, missing or unexpected OpenJFX classpath")
    for path in paths:
        need(fx.sha256(Path(path)) == expected[Path(path).name], "Consumer JAR SHA-256 differs")
    return len(paths)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", type=Path)
    parser.add_argument("--repository-url")
    parser.add_argument("--classifier", required=True, choices=sorted({p[1] for p in fx.CLASSIFIERS.values()}))
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--gradle", type=Path, required=True, help="Pinned root gradlew; consumer does not include root projects")
    parser.add_argument("--maven", help="Optional mvn executable; runs real Maven compilation and classpath verification")
    args = parser.parse_args()
    need(bool(args.repository) != bool(args.repository_url), "Choose exactly one repository input")
    output = args.output.absolute()
    if args.repository_url:
        uri = fx.repository_url(args.repository_url)
        fx.fetch(output.parent / (output.name + "-preflight"), uri, args.classifier)
    else:
        repository = args.repository.resolve()
        fx.verify(repository, args.classifier)
        uri = repository.as_uri()
    prepare(output, args.classifier)
    command = [str(args.gradle.resolve()), "-p", str(output), "resolved", "--no-daemon", "--no-configuration-cache", "--dependency-verification=strict", "--max-workers=1",
               "-PjavafxRepository=" + uri, "-PjavafxClassifier=" + args.classifier]
    if os.name == "nt":
        command = ["cmd", "/c", *command]
    subprocess.run(command, check=True, timeout=300)
    gradle_count = verify_classpath(output, args.classifier)
    maven_count = None
    if args.maven:
        maven = [args.maven, "-B", "-f", str(output / "pom.xml"), "-Dmaven.repo.local=" + str(output / "m2"),
                 "-DjavafxRepository=" + uri, "compile", "org.apache.maven.plugins:maven-dependency-plugin:3.9.0:build-classpath",
                 "-Dmdep.outputFile=" + str(output / "maven-classpath.txt")]
        subprocess.run(["cmd", "/c", *maven] if os.name == "nt" else maven, check=True, timeout=300)
        paths = (output / "maven-classpath.txt").read_text().strip().split(os.pathsep)
        (output / "resolved.txt").write_text("\n".join(paths))
        maven_count = verify_classpath(output, args.classifier)
    (output / "consumer-result.json").write_text(json.dumps({"gradle_resolved_jars": gradle_count, "maven_resolved_jars": maven_count,
        "six_module_api_compile": True, "native_runtime_tests": 0, "version": fx.VERSION, "classifier": args.classifier}, indent=2) + "\n")


if __name__ == "__main__":
    main()
