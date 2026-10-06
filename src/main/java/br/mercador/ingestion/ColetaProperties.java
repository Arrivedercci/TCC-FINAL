package br.mercador.ingestion;

import br.mercador.ingestion.grid.GradeDeVarredura;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Configuracao do job de coleta. */
@ConfigurationProperties(prefix = "mercador.coleta")
public record ColetaProperties(
        boolean habilitado,
        double raioKm,
        int janelaHoras,
        int maxPaginas,
        int intervaloEntreRequisicoesMs,
        int tamanhoDoLote,
        CaixaConfig caixa,
        List<String> termos
) {
    public ColetaProperties {
        raioKm = raioKm <= 0 ? 3.0 : raioKm;
        janelaHoras = janelaHoras <= 0 ? 72 : janelaHoras;
        // A fonte devolve no maximo 4 paginas de 25 (~100 registros), mesmo
        // declarando centenas em totalRegistros. Pedir mais e desperdicio.
        maxPaginas = maxPaginas <= 0 ? 4 : maxPaginas;
        intervaloEntreRequisicoesMs = intervaloEntreRequisicoesMs <= 0 ? 1000 : intervaloEntreRequisicoesMs;
        tamanhoDoLote = tamanhoDoLote <= 0 ? 20 : tamanhoDoLote;
        termos = termos == null ? List.of() : List.copyOf(termos);
    }

    public GradeDeVarredura.CaixaDelimitadora caixaDelimitadora() {
        return caixa == null
                ? GradeDeVarredura.CaixaDelimitadora.salvador()
                : new GradeDeVarredura.CaixaDelimitadora(
                        caixa.latMin(), caixa.lonMin(), caixa.latMax(), caixa.lonMax());
    }

    public record CaixaConfig(double latMin, double lonMin, double latMax, double lonMax) {
    }
}
