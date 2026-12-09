"""Verificacao exata do SMAA: para cada loja, existe vetor de pesos em que ela vence?

Reproduz WeightedScoring (penalidade = soma w_j * pen_ij, menor vence):
  pen_preco = minmax(aparar_p95(custo)), pen_dist = minmax(aparar_p95(dist)),
  pen_comp  = 1 - completude.
LP por loja k: max t  s.a.  w.(pen_i - pen_k) >= t  para todo i != k,
               sum w = 1, w >= 0.
t* > 0 -> vence estritamente em uma regiao de area positiva do simplex;
t* = 0 -> no maximo empata; t* < 0 -> nunca vence.
"""
import csv, math, sys
import numpy as np
from scipy.optimize import linprog

ARQ = sys.argv[1]
rows = [r for r in csv.DictReader(open(ARQ, encoding="utf-8")) if r["braco"] == "cheia"]
n = len(rows)
custo = np.array([float(r["custo_cesta"]) for r in rows])
dist = np.array([float(r["distancia_km"]) for r in rows])
comp = np.array([float(r["completude"]) for r in rows])
score_arq = np.array([float(r["score"]) for r in rows])
nomes = [r["nome"] for r in rows]


def aparar(v, p=0.95):
    o = np.sort(v)
    i = max(0, min(math.ceil(p * len(o)) - 1, len(o) - 1))
    return np.minimum(v, o[i])


def minmax(v):
    a = v.max() - v.min()
    return (v - v.min()) / a if a > 1e-12 else np.zeros_like(v)


P = np.column_stack([minmax(aparar(custo)), minmax(aparar(dist)), 1 - comp])

# 1. reproduz o score do arquivo com os pesos BWM
w_bwm = np.array([0.244444, 0.111111, 0.644444])
print(f"n = {n}; erro max. vs score do arquivo (BWM): {np.abs(P @ w_bwm - score_arq).max():.2e}")

# 2. LP por loja
res = []
for k in range(n):
    D = np.delete(P, k, axis=0) - P[k]          # (n-1) x 3 ; queremos D w >= t
    c = np.array([0, 0, 0, -1.0])               # max t
    A_ub = np.hstack([-D, np.ones((n - 1, 1))]) # -D w + t <= 0
    b_ub = np.zeros(n - 1)
    A_eq = np.array([[1, 1, 1, 0.0]]); b_eq = [1.0]
    b = [(0, None)] * 3 + [(None, None)]
    r = linprog(c, A_ub=A_ub, b_ub=b_ub, A_eq=A_eq, b_eq=b_eq, bounds=b, method="highs")
    res.append((r.x[3], k, r.x[:3]))
res.sort(reverse=True)
print("\nMaiores margens t* (vence se t* > 0):")
for t, k, w in res[:6]:
    print(f"  {t:+.5f}  {nomes[k]:<45} w = {np.round(w,3)}  "
          f"custo {custo[k]:.2f} dist {dist[k]:.3f} comp {comp[k]:.3f}")
venc = [k for t, k, _ in res if t > 1e-9]
emp = [k for t, k, _ in res if abs(t) <= 1e-9]
print(f"\nVencem em regiao de area positiva: {len(venc)} -> {[nomes[k] for k in venc]}")
print(f"Apenas empatam no melhor caso (t*=0): {len(emp)} -> {[nomes[k] for k in emp]}")

# 3. fronteira exata entre os dois vencedores e area exata de cada regiao
a, b = venc[0], venc[1] if len(venc) > 1 else (venc[0], None)
diff = P[a] - P[b]
print(f"\nP[{nomes[a]}] = {np.round(P[a],4)}\nP[{nomes[b]}] = {np.round(P[b],4)}")
# regiao de cada vencedor: poligono no simplex; area via amostragem densa em grade
N = 2000
cnt = {}
tot = 0
for i in range(N + 1):
    for j in range(N + 1 - i):
        w = np.array([i, j, N - i - j]) / N
        s = P @ w
        m = s.min()
        win = np.flatnonzero(s <= m + 1e-12)
        cnt[tuple(win)] = cnt.get(tuple(win), 0) + 1
        tot += 1
print("\nGrade exaustiva do simplex (passo 1/2000):")
for key, v in sorted(cnt.items(), key=lambda x: -x[1]):
    print(f"  {v/tot:7.4f}  {[nomes[k] for k in key]}")

# 4. folga: quanto falta para cada loja que so empata (ou perde) vencer longe do vertice w_c=1
S, A = P[venc[0]], P[venc[1]]
lam = np.linspace(0, 1, 20001)
env = np.minimum(lam * S[0] + (1 - lam) * S[1], lam * A[0] + (1 - lam) * A[1])
print("\nFolga minima (direcao preco/distancia, lojas completas): quanto a penalidade teria de cair")
folgas = []
for k in range(n):
    if k in venc or comp[k] < 1: continue
    f = (lam * P[k, 0] + (1 - lam) * P[k, 1] - env).min()
    folgas.append((f, nomes[k]))
for f, nm in sorted(folgas)[:4]: print(f"  {f:.4f}  {nm}")
print("Maior margem negativa entre as incompletas:", round(max(t for t,k,_ in res if comp[k] < 1), 4))
r = A[1] / S[0]
print(f"\nrazao exata de fronteira w_p/w_d = {r:.4f}; area exata do Atakarejo = 1/(1+r) = {1/(1+r):.4f}")
