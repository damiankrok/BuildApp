# BuildApp 1418 · Działka o dowolnych narożnikach

Każdy narożnik ogrodzenia przesuwa się osobno, a boki mogą iść pod dowolnym kątem.

## Obsługa

- **Narożnik**: ciągnięcie przesuwa go, sąsiednie boki idą za nim.
- **Bok**: ciągnięcie przesuwa go równolegle, sąsiednie boki zostają na swoich liniach.
- **Kropka w środku boku**: dokłada narożnik; usunięty narożnik prostuje bok.
- **Kawałek boku** wysunięty na zewnątrz tworzy uskok.
- **Wymiary i kąty** można wpisać; kolejne wymiary z mapy prowadzą do jej kształtu.
- **Przyciąganie** łapie linie domu i działki, kąt prosty i pełne decymetry.
- **Furtka i brama** przesuwają się po boku i przechodzą na inny.
- **Płot zatrzymuje się na domu**: mówi, dlaczego, i ślizga się wzdłuż ściany.

Zapisane wcześniej działki czytają się bez zmian. Prostokąt i owal zostają.

## Sprawdzone testami

`PlotEditorTest`, `PlotOutlineTest` i `Plots` na dowożonych domach: dowolny ciąg zmian daje jeden zamknięty obrys wokół domu, zapis wraca taki sam, uchwyty nie nachodzą na siebie, a krok ciągnięcia mieści się w założonym czasie.

## Do sprawdzenia na telefonie

Wygoda chwytania narożników palcem i płynność podczas ciągnięcia.
