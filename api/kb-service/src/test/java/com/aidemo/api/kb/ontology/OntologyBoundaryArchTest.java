package com.aidemo.api.kb.ontology;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 本体域架构隔离守卫：确保 ontology 保持零反向耦合，具备未来独立升格为 ontology-service 的条件。
 */
class OntologyBoundaryArchTest {

    @Test
    void ontologyPackageMustNotDependOnKbBusinessPackages() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.aidemo.api.kb");

        ArchRule rule = noClasses()
                .that().resideInAPackage("..ontology..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "..kb.base..",
                        "..kb.ingestion..",
                        "..kb.retrieval..",
                        "..kb.chat..",
                        "..kb.insights..",
                        "..kb.wiki.."
                );
        rule.check(classes);
    }
}
