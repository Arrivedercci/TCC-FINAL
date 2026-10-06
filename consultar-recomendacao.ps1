# Consulta o endpoint de recomendacao com a cesta DIEESE Regiao 2 (Salvador),
# centrada no ponto usado na coleta de 3 km (Imbui).
#
#   .\consultar-recomendacao.ps1
#   .\consultar-recomendacao.ps1 -Preco 0.8 -Distancia 0.1 -Completude 0.1
#   .\consultar-recomendacao.ps1 -RaioKm 5
#
# Sem pesos, usa o padrao do application.yml (0,50 / 0,20 / 0,30).

param(
    [double] $Latitude  = -12.964803,
    [double] $Longitude = -38.4369663,
    [double] $RaioKm    = 3,
    [int]    $Municipio = 2927408,
    [double] $Preco      = -1,
    [double] $Distancia  = -1,
    [double] $Completude = -1
)

# Quantidades sao inteiras na API: e lista de compras, nao a cesta DIEESE
# continua. Arredondado para cima a partir do fator de cesta.
$itens = @(
    @{ gtin = 7898403782387; quantidade = 6 }   # leite Betania 1 L      (6 L)
    @{ gtin = 7896012300213; quantidade = 4 }   # arroz Emocoes 1 kg     (3,6 kg)
    @{ gtin = 7896116900029; quantidade = 5 }   # feijao Kicaldo 1 kg    (4,5 kg)
    @{ gtin = 7897261800011; quantidade = 3 }   # acucar Caete 1 kg      (3 kg)
    @{ gtin = 7891021006071; quantidade = 2 }   # cafe Melitta 250 g     (300 g)
    @{ gtin = 7891107101621; quantidade = 1 }   # oleo Soya 900 mL       (900 mL)
    @{ gtin = 7897318507016; quantidade = 4 }   # manteiga Da Vaca 200 g (750 g)
)

$corpo = @{
    latitude      = $Latitude
    longitude     = $Longitude
    raioKm        = $RaioKm
    municipioIbge = $Municipio
    itens         = $itens
}

if ($Preco -ge 0) {
    $corpo.pesos = @{ preco = $Preco; distancia = $Distancia; completude = $Completude }
}

$json = $corpo | ConvertTo-Json -Depth 5
$r = Invoke-RestMethod -Uri "http://localhost:8080/api/recomendacoes" `
                       -Method Post -Body $json -ContentType "application/json"

Write-Host ""
Write-Host ("situacao: {0}   estrategia: {1}" -f $r.situacao, $r.estrategia)
Write-Host ("pesos: preco {0} | distancia {1} | completude {2}" -f `
            $r.pesos.preco, $r.pesos.distancia, $r.pesos.completude)
Write-Host ("candidatos no raio: {0}   eliminados pelo piso: {1}" -f `
            $r.candidatosEncontrados, $r.eliminadosPeloPiso)
Write-Host ""

$r.mercados | Select-Object -First 10 |
    Format-Table @{L='nota';   E={'{0,5:N1}' -f $_.nota}},
                 @{L='cesta';  E={'{0,7:N2}' -f $_.custoCestaEstimado}},
                 @{L='km';     E={'{0,5:N2}' -f $_.distanciaKm}},
                 @{L='compl.'; E={'{0,5:P0}' -f $_.completude}},
                 @{L='pesou contra'; E={$_.criterioQueMaisPesou}},
                 @{L='mercado'; E={$_.nome}} -AutoSize
