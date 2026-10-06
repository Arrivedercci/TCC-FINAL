package br.mercador;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * A arquitetura hexagonal virando teste (ADR-004).
 *
 * <p>Sem isto, "o dominio nao depende de infraestrutura" e so um desenho bonito
 * no capitulo 3. Com isto, o build QUEBRA quando alguem viola a fronteira - e a
 * monografia pode afirmar a propriedade com prova, nao com promessa.
 */
@AnalyzeClasses(packages = "br.mercador")
class ArquiteturaTest {

    @ArchTest
    static final ArchRule dominio_de_recomendacao_nao_conhece_framework =
            noClasses()
                    .that().resideInAPackage("..recommendation.domain..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework..",
                            "jakarta.persistence..",
                            "jakarta.servlet..",
                            "org.hibernate..",
                            "com.fasterxml.jackson..")
                    .because("o motor de pontuacao e dominio puro: testavel sem subir contexto");

    @ArchTest
    static final ArchRule dominio_nao_depende_de_adapters =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAPackage("..adapter..")
                    .because("a dependencia aponta para dentro: adapters conhecem o dominio, nunca o contrario");

    @ArchTest
    static final ArchRule dominio_nao_depende_de_persistencia =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAPackage("..persistence..")
                    .because("entidades JPA sao detalhe de armazenamento, nao modelo de negocio");

    @ArchTest
    static final ArchRule dtos_da_fonte_nao_vazam_para_o_dominio =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .should().dependOnClassesThat().resideInAPackage("..adapter.precodahora..")
                    .because("PriceSourcePort existe justamente para isolar o formato da fonte (ADR-005)");

    @ArchTest
    static final ArchRule so_o_adapter_conhece_o_formato_da_fonte =
            noClasses()
                    .that().resideOutsideOfPackage("..adapter.precodahora..")
                    .should().dependOnClassesThat().haveSimpleName("RespostaPrecoDaHora")
                    .because("o DTO da fonte nao pode circular pelo sistema - e o vazamento que a ACL previne");
}
