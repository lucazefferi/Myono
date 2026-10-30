SET LOCAL lock_timeout = '5s';

-- Le tre bilirubine, ognuna sulla sua curva (30/10). Nessun dato personale: solo chiavi rimesse a posto.
--
-- Luca, con la pagina della bilirubina indiretta che aveva sei prelievi da due referti: «Le mette tutte e tre in
-- bilirubinemia indiretta e crea grafici sbagliati». Il catalogo (LabAnalyte) aveva solo la totale, e non conosceva
-- «bilirubinemia»: per la diretta e l'indiretta Java non trovava niente, e il modello sceglieva la voce più vicina
-- dell'elenco, la totale, per tutte e tre. Ora il catalogo ha la diretta e l'indiretta, e una chiave del modello non vale
-- su un nome che la voce esclude (LabAnalyte.excludes). Qui le righe salvate prima, con le regole di oggi.
--
-- L'indiretta per prima: «indiretta» contiene «diretta», e «non coniugata» contiene «coniugata». Sulla totale salvata
-- dal modello, e sulle chiavi del nome (x-bilirubina-diretta, x-bilirubinemia-...) che Java dava senza il modello.
UPDATE lab_values SET analyte = 'bilirubin-indirect'
 WHERE (analyte = 'bilirubin' OR analyte LIKE 'x-bilirubin%')
   AND name ~* '(indirett|indirect|non[^a-z]*coniugat|unconjugat)';

UPDATE lab_values SET analyte = 'bilirubin-direct'
 WHERE (analyte = 'bilirubin' OR analyte LIKE 'x-bilirubin%')
   AND name ~* '(^|[^a-z])(dirett|direct|coniugat|conjugat)';

-- «Bilirubinemia» da sola e «bilirubinemia totale» sono la totale, che prima Java non riconosceva.
UPDATE lab_values SET analyte = 'bilirubin' WHERE analyte IN ('x-bilirubinemia', 'x-bilirubinemia-totale');

-- Le bilirubine delle urine non si toccano: là è un esame solo, e la chiave comincia con «urine-».
