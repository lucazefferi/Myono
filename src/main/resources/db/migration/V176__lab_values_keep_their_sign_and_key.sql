SET LOCAL lock_timeout = '5s';

-- Le analisi, il terzo giro (25/10). Due cose, nessun dato personale: una colonna, e le chiavi rimesse a posto.
--
-- 1. Il segno di un risultato fuori dalla scala dello strumento: «< 1,0» (il cortisolo di un referto del 29/09) si salva
--    come 1,0 con «<». Fino a qui un risultato così non si leggeva, e spariva dal referto. Nullo per un numero esatto.
ALTER TABLE lab_values ADD COLUMN qualifier VARCHAR(1) CHECK (qualifier IN ('<', '>'));

-- 2. Le chiavi salvate con le regole di prima, rimesse con quelle di oggi (LabAnalyte.keyOf). Luca ha scelto che si
--    sistemino da sole («sì a tutto»), invece di ricaricare i referti. Ognuna è stata vista sul telefono:
--
--    a. L'emoglobina glicata scritta «glicosilata» era finita sull'emoglobina, e così le sue unità (% e mmol/mol, che
--       l'emoglobina non ha).
UPDATE lab_values SET analyte = 'hba1c'
 WHERE analyte = 'hemoglobin'
   AND (lower(name) LIKE '%glicosilat%' OR lower(name) LIKE '%glicat%' OR lower(name) LIKE '%a1c%'
        OR lower(replace(coalesce(unit, ''), ' ', '')) IN ('%', 'mmol/mol'));

--    b. L'emoglobina delle urine (in mg/dl: quella del sangue è in g/dl o g/l) era sulla curva del sangue, e la curva
--       l'aveva convertita in 15700 mg/dl.
UPDATE lab_values SET analyte = 'urine-hemoglobin'
 WHERE analyte = 'hemoglobin' AND lower(replace(coalesce(unit, ''), ' ', '')) = 'mg/dl';

--    c. La formula leucocitaria in percentuale e quella in conteggio avevano la stessa chiave: due righe uguali nella
--       voce, e due misure diverse sullo stesso grafico. Le cellule che il catalogo non aveva (monociti, eosinofili,
--       basofili) entrano nel catalogo.
UPDATE lab_values SET analyte = 'monocytes' WHERE analyte = 'x-monociti';
UPDATE lab_values SET analyte = 'eosinophils' WHERE analyte = 'x-eosinofili';
UPDATE lab_values SET analyte = 'basophils' WHERE analyte = 'x-basofili';
UPDATE lab_values SET analyte = analyte || '-pct'
 WHERE analyte IN ('neutrophils', 'lymphocytes', 'monocytes', 'eosinophils', 'basophils')
   AND (trim(coalesce(unit, '')) = '%' OR name LIKE '%\%%');

--    d. Gli indici delle piastrine e dei globuli rossi che il nome faceva prendere per un altro esame: «PDW-Distribuzione
--       Piastrine» non sono le piastrine, «RDW-SD» non è l'RDW-CV.
UPDATE lab_values SET analyte = 'pdw' WHERE analyte = 'platelets' AND name ~* '(^|[^a-z])pdw([^a-z]|$)';
UPDATE lab_values SET analyte = 'mpv' WHERE analyte = 'platelets' AND name ~* '(^|[^a-z])mpv([^a-z]|$)';
UPDATE lab_values SET analyte = 'p-lcr' WHERE analyte = 'platelets' AND name ~* '(^|[^a-z])p[- ]?lcr([^a-z]|$)';
UPDATE lab_values SET analyte = 'rdw-sd' WHERE analyte = 'rdw' AND name ~* 'rdw[- ]?sd';

--    e. Gli esami entrati nel catalogo, che prima avevano la chiave del loro nome.
UPDATE lab_values SET analyte = 'lh' WHERE analyte LIKE 'x-luteotropina%' OR analyte = 'x-lh';
UPDATE lab_values SET analyte = 'fsh' WHERE analyte LIKE 'x-follitropina%' OR analyte = 'x-fsh';
UPDATE lab_values SET analyte = 'prolactin' WHERE analyte LIKE 'x-prolattina%' OR analyte = 'x-prl';
UPDATE lab_values SET analyte = 'vitamin-d' WHERE analyte LIKE 'x-vitamina-d3%';

--    f. Un esame fuori catalogo in percentuale ha la sua chiave, come «Granulociti immaturi %» accanto al «#».
UPDATE lab_values SET analyte = left(analyte, 44) || '-pct'
 WHERE analyte LIKE 'x-%' AND analyte NOT LIKE '%-pct' AND trim(coalesce(unit, '')) = '%';

-- Quello che non si sa riconoscere dopo, non si tocca: la creatinina delle urine salvata con le regole di prima ha la
-- chiave del sangue, e il grafico la tiene fra le «Misure diverse» (LabTrendView: oltre venti volte la fascia).
