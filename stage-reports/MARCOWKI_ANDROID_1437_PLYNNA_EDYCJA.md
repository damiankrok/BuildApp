# Android 1437 — płynna edycja domu

OWNER: „Edycja domu powinna mieć animacje i płynność jak w Tiny Glade, zrób audyt i popraw co działa.”

## Audyt: co przeskakiwało

| Chwila | Było | Jest |
|---|---|---|
| Ciągnięcie ściany, dachu, balkonu | kształt zmieniał się skokiem z każdą odpowiedzią silnika | dochodzi do palca na sprężynie, bez wybiegania |
| Puszczenie | nowy dom pojawiał się w jednej klatce | ten sam ruch trwa dalej, element osiada |
| Odmowa | element wracał skokiem | wraca od miejsca, w którym był widoczny |
| Wpisana liczba, „+” i „−”, cofnięcie, ponowienie | skok | dom przechodzi z kształtu w kształt |
| Dodanie | element był od razu | okno i drzwi rozwijają się w otworze, reszta wyrasta od podstawy |
| Usunięcie | cisza do odpowiedzi silnika, potem nagły brak | znika od razu po dotknięciu; po odmowie wraca |
| Kolor i materiał | zmiana w jednej klatce | nowa warstwa rozlewa się od miejsca dotyku, także przez styki ścian |
| Chwila puszczenia | sprzątanie starego domu w tej samej klatce, stąd przycięcie | sprzątanie rozłożone na kolejne klatki |
| Nowy kolor | czekał, aż przeliczą się ogród, światła i krawędzie | używa tego, co stoi: farba nie przesuwa ścian |
| Ścieżka ogrodowa | balkon wysunięty poza taras przerzucał ją na drugi bok domu | zostaje, bo pod balkonem się przechodzi |
| Obrys | znikał na czas ciągnięcia | idzie razem z elementem |
| Uchwyty | pojawiały się od razu | wychodzą z elementu na sprężynie |
| Odczucie ciągnięcia | drgnięcie tylko przy przyciągnięciu | cichy ząbek i drgnięcie co 10 cm albo co 5° |

Zostało bez zmian, bo już było płynne: panel edycji i jego strony, linie pomocnicze, wejście do widoku z góry,
układanie nowego pokrycia dachu.

## Jak to działa

- `presentation/HouseFlow.kt`: każdy element ma pudełko, w którym jest widoczny. Sprężyna prowadzi je tam, gdzie
  element należy teraz: w odpowiedzi silnika dla palca, w nowym domu albo, po odmowie, z powrotem. Wszystkie sprężyny mają
  to samo prawo ruchu, więc ściany stykające się przed zmianą i po niej stykają się także w drodze.
- Kształty nadal pochodzą tylko z kompilatora. Pudełko jedynie niesie gotową siatkę, nic nie jest zapisywane w domu.
- Ściana przecięta na dwie albo złożona z powrotem jest dla oka tą samą ścianą: nic nie wyrasta i nic nie znika.
- W widoku z góry wysokości się nie ruszają, bo są tam przycięte.
- `render/PaintFront.kt` i materiał `technical.mat`: stary kolor i stara faktura są widoczne, dopóki nie dojdzie do nich
  nowa warstwa.
- Nowy dom czeka najwyżej ćwierć sekundy, aż zniknie to, co z niego usunięto.
- `ScenePresentation.repainted`: przy samej zmianie koloru albo materiału zostają krawędzie, światła, ogród i trasa
  kosiarki. Zmieniony materiał dachu układa pokrycie na nowo. Taras i drewno liczone są w całości, bo od nich zależą ścieżka i lampy.
- Stary dom schodzi z karty graficznej po kawałku, około 1,5 ms na klatkę, a jego tekstury światła na końcu.
- Przy wyłączonych animacjach w systemie wszystko staje na miejscu od razu.

## Sprawdzone

- Testy aplikacji: 1396 w 166 klasach, 0 błędów, 3 pominięte, a po nich jeszcze jeden test, opisany niżej. Lint: 0 błędów, 82 ostrzeżenia (jak wcześniej).
  Testy architektury: 339 przeszło, 19 znanych błędów (bez zmian).
- Emulator, dom w edycji, ruch zatrzymany w połowie drogi:
  - Cofnięcie wysunięcia balkonu o 1,20 m: tuż po podmianie domu balkon jest widoczny w starym kształcie, a po kilku
    klatkach 3 cm od nowego miejsca. Obrys i strzałki trzymają się tego, co widać.
  - Usunięte okno maleje w swoim otworze (z 1,10 × 2,30 m do 0,32 × 0,67 m w chwili zdjęcia), zanim ściana się zamknie.
    Po cofnięciu wyrasta ze środka otworu.
  - Nowy kolor rozlewa się po ścianie od miejsca dotknięcia, z poszarpanym brzegiem. Zdjęcie pokazało przy tym błąd: na
    ścianie z kilku części na chwilę wychodziła drewniana łata, bo stary kolor brany był z innej części. Część rozpoznaje
    się teraz po miejscu, w którym leży (`SceneObject.partBefore`). Poprawkę sprawdza test na prawdziwym domu
    (`HouseEditorEngineTest`, malowanie ściany garażu) i zdjęcie z emulatora: farba rozlewa się po starym, ciemnym kolorze.
  - Ogrodowa ścieżka zostaje po swojej stronie domu, gdy balkon wysuwa się nad taras.
- Klatka, w której dom się podmienia, trwała na emulatorze 392–473 ms, a teraz trwa 103–146 ms. Emulator rysuje bez karty
  graficznej, więc na telefonie liczby będą inne.
- Nie sprawdzono na telefonie: płynności przy 120 Hz, dźwięku i wibracji przy ciągnięciu.
