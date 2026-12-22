# BuildApp 1418 · Silnik edycji w aplikacji i podmiana domu na miejscu

Silnik edycji działa w telefonie w osobnym procesie. Każda zmiana jest zapisana, a nowy dom zastępuje stary w jednej klatce, bez ekranu ładowania. Na telefonie tego jeszcze nie widziano.

## Co się dzieje po zmianie

1. Silnik zapisuje zmianę i liczy nowy dom.
2. Aplikacja czyta go i liczy wszystko poza głównym wątkiem, kilka rzeczy naraz.
3. Nowe części trafiają na kartę po kilka milisekund na klatkę, a stary dom jest cały czas rysowany.
4. W jednej klatce stary dom znika, a nowy stoi.

| Zostaje | Zmienia się |
| --- | --- |
| kamera, zaznaczenie, warstwy, wygląd, pogoda, lampy | statystyki budowy, plan pokoi, etapy, światła |
| działka, ogród, wyspa, chmury, otwarte drzwi i brama | rośliny, na których stanął dom, odsuwają się |
| śnieg na częściach, które się nie ruszyły | reszta śniegu, kałuże: chwilę później |

Działka jest teraz mierzona od środka dostarczonego domu. Bez tego przesunięcie jednej ściany o metr przesuwałoby cały ogród o pół metra.

## Gdy coś pójdzie źle

- Silnik padł w trakcie zmiany: wstaje, odtwarza zapis i po numerze wersji sprawdza, czy zmiana już jest. Po drugim upadku zmiana jest porzucana, a dom zostaje, jaki był.
- Aplikacja w tle: po 45 s silnik jest zwalniany i wraca sam.
- Nowa wersja domu w aplikacji: widać dostarczony dom, poprawki są nakładane po cichu. Gdy się nie da, czekają na dysku.
- Pełny dysk, brak modelu, telefon bez silnika: edytor mówi, co jest nie tak.
- Usunięcie domu usuwa jego poprawki. Koszty i postęp usuniętego pokoju zostają.

Przy starcie edytowany dom otwiera się bez silnika. Domy z analizy można edytować od tej wersji; starsze trzeba przeanalizować ponownie.

## Liczby

Zmierzone na serwerze (4 rdzenie dzielone z innymi), dom marcówkowy:

| | ms |
| --- | --- |
| silnik: jedna zmiana (ściana, okno, dach) | 75–350, zwykle ok. 200 |
| odczyt sceny | ok. 30 |
| wszystko, co się z niej liczy | ok. 70 (przedtem ok. 115 po kolei) |
| w tym krawędzie | 41 (przedtem ok. 80–115) |

Test z prawdziwym silnikiem na zimnej maszynie dawał 0,4–1,8 s na pierwszą zmianę domu. Na szybkim telefonie szacuję 0,3–0,5 s, a pierwszą zmianę po starcie nieco dłużej. Prawdziwą liczbę poda dziennik telefonu, wiersz `house changed`.

## Sprawdzone

- 1043 testy aplikacji: 0 błędów, 4 pominięte. Lint czysty, testy na urządzenie się kompilują.
- Prawdziwy silnik na wszystkich sześciu domach: zmiana, podmiana, zabicie silnika, cofnięcie i ten sam dom co przed zmianą.
- Testy architektury w TypeScript: te same błędy co na `main`, żadnego nowego.

Tylko telefon powie: czy klatka podmiany nie szarpie, ile trwa całość, jak zachowuje się proces po dłuższej przerwie i czy po kilkudziesięciu zmianach pamięć nie rośnie. Test na urządzeniu: `HouseEditorDeviceTest`.
