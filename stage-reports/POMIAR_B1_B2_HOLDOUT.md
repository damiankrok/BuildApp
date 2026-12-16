# Pomiar po B1+B2 na 12 domach holdout (w tym 6 zapieczętowanych)

Kod: `main` 153d030c (solver 2.47.0), ścieżka telefonu (`l1/local-run.ts`, `DESCRIBE=ON`), offline z cache bajtów,
`JOBS=2` na 4 vCPU (równolegle pracował inny agent — czasy zawyżone). Porównanie z biegiem A2 (kod e84ced5a przed
poprawkami). Z domów zapieczętowanych zebrano wyłącznie liczby z `inventory.py`; ich błędów, rysunków i podglądów nie
oglądano. Powierzchnia = płyta najniższej kondygnacji naziemnej vs „powierzchnia zabudowy” ze strony.

| Dom | Zbiór | Przed: wynik / obrys / otwory przyjęte | Po: wynik / obrys / otwory przyjęte | Kondygnacje | Dach płaski przyjęty | Lukarny | Kominy |
|---|---|---|---|---|---|---|---|
| robiniach | inspect | model / +2% / 2 z 12 | model / +2% / 1 z 12 | 2 | 1 | 0 | 0 |
| dziewannie | inspect | model / −18% / 6 z 16 | model / −21% / 7 z 19 | 3 | 0 | 0 | 0 (było 2) |
| bursztynkach | inspect | odmowa | model / −2% / 2 z 16 | 2 | 0 | 0 | 2 |
| diaskiach | inspect | odmowa | model / −20% / 13 z 19 | 2 | 1 | 0 | 0 |
| kalateach | inspect | model / −16% / 18 z 31 | model / −16% / 9 z 31 | 2 | 3 | 0 | 1 |
| jalowcach | inspect | model / 0% / 10 z 12 | model / 0% / 0 z 12 | 1 | 1 | 0 | 2 |
| andromedach | sealed | odmowa | model / −27% / 2 z 14 | 3 | 0 | 0 | 2 |
| kliwiach | sealed | odmowa | model / +18% / 8 z 9 | 1 | 2 | 0 | 0 |
| galuszkach | sealed | model / −2% / 7 z 14 | model / −2% / 7 z 14 | 1 | 1 | 0 | 1 |
| plumeriach | sealed | model / −5% / 1 z 11 | model / −5% / 1 z 11 | 1 | 1 | 0 | 0 |
| ipomeach | sealed | odmowa | model / −6% / 0 z 11 | 2 | 0 | 0 | 2 |
| dabrowkach | sealed | model / −19% / 13 z 26 | model / −19% / 12 z 27 | 3 | 2 | 0 | 0 |

## Podsumowanie

| | Przed (A2) | Po B1+B2 |
|---|---|---|
| Model powstał | 7/12 (inspect 4/6, sealed 3/6) | **12/12** (inspect 6/6, sealed 6/6) |
| Obrys w ±6 % strony | 4/12 | **6/12** (inspect 3/6, sealed 3/6) |
| Otwory przyjęte zamiast odczytanych (wszystkie gotowe modele) | 47 % (57/122) | **32 % (62/195)** |
| Te same 7 domów co przed | 47 % | 29 % |
| Lukarny zbudowane | 0 | 0 |
| Czas / pamięć szczytowa | 3:23–8:39, ≤1091 MiB | 2:25–6:31, ≤1153 MiB |

## Wnioski uczciwe

- **Odmowy zniknęły także na domach zapieczętowanych** (3 z 3 wcześniej odrzuconych mają model). Dwa z nich mają obrys
  daleko od strony (−27 %, +18 %) — model przybliżony, oznaczony jako przybliżony.
- **Zysk na otworach nie przeniósł się na domy zapieczętowane.** Na domach inspect przyjętych otworów jest o wiele mniej
  (51 % → 23 %), na trzech zapieczętowanych, które miały model wcześniej, prawie bez zmian (21/51 → 20/52). To albo
  różnica w samych źródłach (np. brak elewacji z wysokościami), albo dopasowanie rejestracji do domów oglądanych —
  rozstrzygnąć można tylko na nowej, świeżej próbie, nie zaglądając do zapieczętowanych.
- **dziewannie** ma teraz poprawny poziom ±0 i 3 kondygnacje, ale straciła oba kominy i obrys nadal −21 %.
- Lukarny/jaskółki: nadal 0 we wszystkich modelach — w toku etap B3.
