package br.mercador.ingestion.adapter.precodahora;

import br.mercador.ingestion.ConsultaPrecos;
import br.mercador.ingestion.FonteIndisponivelException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Cliente HTTP da consulta publica do Preco da Hora.
 *
 * <p><b>Este cliente nao deve ser ligado sem autorizacao da SEFAZ-BA</b>
 * (ADR-010). Ele existe desligado para que o adapter possa ser desenvolvido e
 * testado contra fixtures, e para estar pronto se a autorizacao sair.
 *
 * <p>A sessao e uma sessao Flask: um GET na pagina devolve o cookie de sessao e
 * um token CSRF embutido no HTML, que precisa acompanhar cada POST. Tokens
 * expiram, entao a sessao e renovada sob demanda.
 */
public class PrecoDaHoraClient {

    private static final Logger log = LoggerFactory.getLogger(PrecoDaHoraClient.class);

    /**
     * Padroes conhecidos de token CSRF em paginas Flask/Flask-WTF.
     *
     * <p><b>A VERIFICAR contra o HTML real.</b> Se nenhum casar, o cliente falha
     * com mensagem explicita em vez de mandar POST sem token e receber 400 -
     * que seria muito mais dificil de diagnosticar.
     */
    private static final List<Pattern> PADROES_CSRF = List.of(
            Pattern.compile("name=[\"']csrf[_-]?token[\"']\\s+value=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("content=[\"']([^\"']+)[\"']\\s+name=[\"']csrf[_-]?token[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("name=[\"']csrf[_-]?token[\"']\\s+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE),
            Pattern.compile("csrf[_-]?token[\"']?\\s*[:=]\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE)
    );

    private final RestClient rest;
    private final String baseUrl;

    private volatile Sessao sessao;

    public PrecoDaHoraClient(String baseUrl) {
        this.baseUrl = baseUrl;
        this.rest = RestClient.builder().baseUrl(baseUrl).build();
    }

    public RespostaPrecoDaHora consultar(ConsultaPrecos consulta) {
        Sessao atual = sessaoValida();
        try {
            return postar(consulta, atual);
        } catch (SessaoExpiradaException e) {
            log.debug("Sessao expirada; renovando e repetindo a consulta");
            this.sessao = null;
            return postar(consulta, sessaoValida());
        }
    }

    private RespostaPrecoDaHora postar(ConsultaPrecos consulta, Sessao sessao) {
        MultiValueMap<String, String> corpo = new LinkedMultiValueMap<>();
        corpo.add("termo", consulta.termo());
        corpo.add("horas", String.valueOf(consulta.janelaHoras()));
        corpo.add("latitude", String.valueOf(consulta.latitude()));
        corpo.add("longitude", String.valueOf(consulta.longitude()));
        corpo.add("raio", String.valueOf(consulta.raioKm()));
        corpo.add("pagina", String.valueOf(consulta.pagina()));
        corpo.add("ordenar", consulta.ordenacao().valor());

        try {
            ResponseEntity<RespostaPrecoDaHora> resposta = rest.post()
                    .uri("/produtos/")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .header("X-CSRFToken", sessao.csrfToken())
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header(HttpHeaders.COOKIE, sessao.cookieHeader())
                    .header(HttpHeaders.ORIGIN, baseUrl)
                    .header(HttpHeaders.REFERER, baseUrl + "/produtos/")
                    .body(corpo)
                    .retrieve()
                    .onStatus(status -> status.value() == 400 || status.value() == 403,
                            (req, res) -> {
                                throw new SessaoExpiradaException();
                            })
                    .toEntity(RespostaPrecoDaHora.class);

            RespostaPrecoDaHora corpoResposta = resposta.getBody();
            if (corpoResposta == null) {
                throw new FonteIndisponivelException("Resposta vazia da fonte");
            }
            return corpoResposta;

        } catch (SessaoExpiradaException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new FonteIndisponivelException("Falha ao consultar a fonte: " + e.getMessage(), e);
        }
    }

    private Sessao sessaoValida() {
        Sessao atual = this.sessao;
        if (atual != null) {
            return atual;
        }
        synchronized (this) {
            if (this.sessao == null) {
                this.sessao = abrirSessao();
            }
            return this.sessao;
        }
    }

    private Sessao abrirSessao() {
        ResponseEntity<String> pagina;
        try {
            pagina = rest.get().uri("/produtos/").retrieve().toEntity(String.class);
        } catch (RuntimeException e) {
            throw new FonteIndisponivelException("Nao foi possivel abrir sessao: " + e.getMessage(), e);
        }

        List<String> setCookies = pagina.getHeaders().getOrDefault(HttpHeaders.SET_COOKIE, List.of());
        if (setCookies.isEmpty()) {
            throw new FonteIndisponivelException(
                    "A pagina nao devolveu cookie de sessao - o fluxo de autenticacao mudou");
        }

        String cookieHeader = setCookies.stream()
                .map(c -> c.split(";", 2)[0])
                .collect(Collectors.joining("; "));

        String html = pagina.getBody() == null ? "" : pagina.getBody();
        String token = extrairCsrf(html);

        log.info("Sessao aberta na fonte ({} cookies)", setCookies.size());
        return new Sessao(cookieHeader, token);
    }

    static String extrairCsrf(String html) {
        for (Pattern padrao : PADROES_CSRF) {
            Matcher m = padrao.matcher(html);
            if (m.find()) {
                return m.group(1);
            }
        }
        throw new FonteIndisponivelException("""
                Token CSRF nao encontrado no HTML da pagina.
                Nenhum dos padroes conhecidos casou. Inspecione o HTML de                 GET /produtos/ e acrescente o padrao correto em                 PrecoDaHoraClient.PADROES_CSRF. Sem o token, o POST retorna 400.                """);
    }

    private record Sessao(String cookieHeader, String csrfToken) {
    }

    private static class SessaoExpiradaException extends RuntimeException {
        SessaoExpiradaException() {
            super("Sessao expirada ou token invalido");
        }
    }
}
