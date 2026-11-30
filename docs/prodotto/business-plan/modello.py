"""Il modello finanziario del business plan di Myono (30/11/2026). Ogni numero dei due documenti esce da qui.

Le ipotesi sono in IPOTESI, ognuna con il perché. Si rilancia con `python3 modello.py` e scrive modello.json, che i due
documenti leggono. Prudente di proposito: niente marketing a pagamento grande, un mercato iniziale italiano, conversioni
basse, nessun compenso ai fondatori nei costi (detto a parte).
"""
import json

IVA = 0.22
EUR_PER_USD = 1 / 1.124

IPOTESI = {
    # Oggi (30/11/2026)
    "oggi_tester_b2c": 15,
    "oggi_pt": 2,
    "oggi_atleti_pt": 15,  # 10 + 5
    # B2C: prezzo
    "pro_annuale_lordo": 99.0,       # € IVA inclusa, la landing
    "pro_mensile_lordo": 12.99,
    "quota_annuale": 0.70,           # chi paga, quanti scelgono l'annuale (si vende l'annuale, DECISIONI 2026-11-07 (27))
    "mesi_pagati_mensile": 7,        # un mensile paga in media 7 mesi l'anno prima di lasciare o passare all'annuale
    "stripe_percento": 0.015,
    "stripe_fisso": 0.25,
    # B2C: costo del modello, misurato il 21/11 (OPERAZIONI, ramo costi-ai-misurati) e i tetti di oggi
    "ai_pro_mese": 0.60,             # € al mese per un Pro: 0,50 misurato, +20% di margine
    "ai_free_mese": 0.10,            # € al mese per un Gratuito attivo (tetto 0,34 $ = 0,30 €)
    # B2C: crescita (utenti attivi al mese a fine anno) e conversione
    "mau_fine_anno": [600, 3000, 9000, 20000, 36000],
    "conversione_pagante": [0.04, 0.045, 0.05, 0.05, 0.05],   # paganti / attivi
    "cac_pagante": [15, 20, 25, 25, 25],                      # € per pagante nuovo (contenuti, community, un po' di ads)
    # B2B: prezzi confermati da Luca (30/11), IVA esclusa
    "b2b_prezzi": {"Starter": 29, "Pro": 59, "Studio": 129},
    "b2b_mix": {"Starter": 0.55, "Pro": 0.38, "Studio": 0.07},
    "b2b_atleti": {"Starter": 4, "Pro": 11, "Studio": 28},
    "b2b_ai_atleta_mese": 0.80,      # 0,50 € dell'atleta + 0,30 € della cassa del trainer (bozza B2B §5, rifatta al ribasso)
    "pt_paganti_fine_anno": [12, 45, 110, 200, 300],
    "cac_pt": [120, 150, 150, 150, 150],   # € per trainer nuovo: demo, prova di 3 mesi, contatti diretti
    "churn_pt_anno": 0.30,
    # Costi fissi (€ all'anno). Stime da confermare: la fattura di Railway e il commercialista non sono nel repository.
    "infra_base": [1200, 1800, 3000, 4800, 7200],        # Railway (app + PostgreSQL), Cloudflare, dominio, email
    "infra_per_mau_anno": 0.12,                           # € per utente attivo all'anno, oltre la base
    "store_anno": 115,                                    # Apple 99 $ + Google 25 $ una volta
    "commercialista": [2500, 3000, 3500, 4000, 4500],
    "legale_privacy": [4000, 2500, 3000, 3000, 3500],     # DPIA, contratti B2B, informative, avvocato (DA-FARE)
    "assicurazione": [800, 900, 1200, 1500, 1800],
    "strumenti": [600, 900, 1200, 1500, 1800],            # GitHub, design, posta, firme
    "marketing_fisso": [3000, 6000, 12000, 18000, 24000], # contenuti, video, eventi, fiere del fitness
    # Persone: zero nei primi due anni (i fondatori non si pagano); dal terzo un collaboratore a metà tempo, dal quarto uno pieno
    "persone": [0, 0, 18000, 36000, 54000],
}

ANNI = [2027, 2028, 2029, 2030, 2031]


def netto_annuo_pagante(h):
    a = h["pro_annuale_lordo"] / (1 + IVA)
    a -= h["pro_annuale_lordo"] * h["stripe_percento"] + h["stripe_fisso"]
    m_lordo = h["pro_mensile_lordo"]
    m = h["mesi_pagati_mensile"] * (m_lordo / (1 + IVA) - (m_lordo * h["stripe_percento"] + h["stripe_fisso"]))
    return h["quota_annuale"] * a + (1 - h["quota_annuale"]) * m


def modello(h=IPOTESI):
    netto = netto_annuo_pagante(h)
    righe = []
    mau_prima, pag_prima, pt_prima = h["oggi_tester_b2c"], 0, 0
    prezzo_pt = sum(h["b2b_prezzi"][k] * h["b2b_mix"][k] for k in h["b2b_prezzi"])
    atleti_pt = sum(h["b2b_atleti"][k] * h["b2b_mix"][k] for k in h["b2b_atleti"])
    for i, anno in enumerate(ANNI):
        mau = h["mau_fine_anno"][i]
        pag = round(mau * h["conversione_pagante"][i])
        mau_medi = (mau_prima + mau) / 2
        pag_medi = (pag_prima + pag) / 2
        free_medi = mau_medi - pag_medi
        ricavi_b2c = pag_medi * netto
        nuovi_pag = max(0, pag - pag_prima * 0.75)  # un quarto dei paganti di inizio anno se ne va nell'anno
        ai_b2c = pag_medi * h["ai_pro_mese"] * 12 + free_medi * h["ai_free_mese"] * 12
        stripe_b2c = 0  # già tolto dal netto
        cac_b2c = nuovi_pag * h["cac_pagante"][i]
        pt = h["pt_paganti_fine_anno"][i]
        pt_medi = (pt_prima + pt) / 2
        if i == 0:
            pt_medi = pt * 0.4  # i primi tre mesi sono di prova gratuita, e si parte da 2 trainer in prova
        ricavi_b2b = pt_medi * prezzo_pt * 12 * (1 - h["stripe_percento"])
        atleti_b2b = pt_medi * atleti_pt
        ai_b2b = atleti_b2b * h["b2b_ai_atleta_mese"] * 12
        nuovi_pt = max(0, pt - pt_prima * (1 - h["churn_pt_anno"]))
        cac_b2b = nuovi_pt * h["cac_pt"][i]
        infra = h["infra_base"][i] + (mau_medi + atleti_b2b) * h["infra_per_mau_anno"]
        fissi = (infra + h["store_anno"] + h["commercialista"][i] + h["legale_privacy"][i] + h["assicurazione"][i]
                 + h["strumenti"][i] + h["marketing_fisso"][i] + h["persone"][i])
        ricavi = ricavi_b2c + ricavi_b2b
        costi = ai_b2c + ai_b2b + cac_b2c + cac_b2b + fissi
        righe.append({
            "anno": anno, "mau": mau, "paganti": pag, "pt": pt, "atleti_pt": round(pt * atleti_pt),
            "ricavi_b2c": round(ricavi_b2c), "ricavi_b2b": round(ricavi_b2b), "ricavi": round(ricavi),
            "ai_b2c": round(ai_b2c), "ai_b2b": round(ai_b2b), "acquisizione": round(cac_b2c + cac_b2b),
            "infra": round(infra), "altri_fissi": round(fissi - infra - h["persone"][i] - h["marketing_fisso"][i]),
            "marketing": h["marketing_fisso"][i], "persone": h["persone"][i],
            "costi": round(costi), "risultato": round(ricavi - costi),
            "margine_lordo": round((ricavi - ai_b2c - ai_b2b) / ricavi * 100) if ricavi else 0,
        })
        mau_prima, pag_prima, pt_prima = mau, pag, pt
    cumulato = 0
    for r in righe:
        cumulato += r["risultato"]
        r["cumulato"] = cumulato
    return {
        "ipotesi": h, "netto_annuo_pagante": round(netto, 2), "prezzo_medio_pt": round(prezzo_pt, 2),
        "atleti_medi_pt": round(atleti_pt, 1), "righe": righe,
        "per_pagante": {"ricavo_mese": round(netto / 12, 2), "ai_mese": h["ai_pro_mese"],
                        "margine_mese": round(netto / 12 - h["ai_pro_mese"], 2)},
        "per_pt": {"ricavo_mese": round(prezzo_pt, 2), "ai_mese": round(atleti_pt * h["b2b_ai_atleta_mese"], 2)},
    }


if __name__ == "__main__":
    out = modello()
    json.dump(out, open(__file__.replace("modello.py", "modello.json"), "w"), indent=1, ensure_ascii=False)
    for r in out["righe"]:
        print(r)
    print(out["netto_annuo_pagante"], out["prezzo_medio_pt"], out["atleti_medi_pt"], out["per_pagante"], out["per_pt"])
