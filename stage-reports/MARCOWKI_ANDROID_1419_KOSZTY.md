# BuildApp 1419 · Tablica kosztów i żywe chmury

OWNER: „zbyt wiele jest ukryte”, „brakuje jednego spisu bez wybierania pokoju po pokoju”. Lista kosztów otwierała się dotąd tylko po przytrzymaniu kwoty, a statystyki pokazywały jedno miejsce i jeden podział naraz.

## Tablica (`CostBoardSheet`, `CostBoard`)

- Stuknięcie w „Wydano” otwiera całą księgę na jednym ekranie. Przytrzymanie prowadzi do statystyk na domu.
- **Zestawienie**: kategorie, miejsca, etapy, rodzaje i miesiące obok siebie, pod nimi wpisy.
- Dotknięcie wiersza zawęża całą resztę. Karta, w której wybrano wiersz, pokazuje nadal wszystkie swoje, więc zmiana wyboru to jedno dotknięcie.
- **Tabela**: każde pomieszczenie planu (także bez kosztów) i każda kategoria, etap, rodzaj albo miesiąc. Nazwy i sumy stoją, kolumny się przewijają. Dotknięcie pola pokazuje jego wpisy.
- **Na domu**: to samo miejsce w statystykach 3D.
- „+” z tablicy przejmuje wybrane miejsce, kategorię, etap i rodzaj.

Kwoty na kartach są zaokrąglone do złotego, wpisy i suma na górze są dokładne. Podział rachunku między pokoje bierze się z `CostStatistics`, tablica niczego nie dzieli sama.

## Dodawanie

- Cztery najczęściej używane kategorie jako kafelki, „Wszystkie” otwiera siatkę po trzy w rzędzie.
- Ostatnie miejsca nad rzutem.
- „Zapisz i dodaj następny”: zostają data, miejsce i kategoria.
- Strzałka przy wpisie powtarza go z dzisiejszą datą, bez notatki i ilości.

## Chmury pod wyspą (`sea.mat`)

- Kłęby unoszą się i przetaczają z wiatrem, ich podstawy stoją, więc skały nie tracą styku.
- Drobna i duża faktura płyną w różnych kierunkach.
- Po chmurach przechodzą szerokie plamy światła.
- Wszystko obraca się całkowitą liczbę razy w pętli wiatru (96 s), więc nie ma skoku. Liczba odczytów tekstur i trójkątów się nie zmieniła.
- Największe wychylenie zostawia zapas do najniższego położenia oka kamery.

## Do sprawdzenia na telefonie

Płynność chmur przy 120 Hz i to, czy ich ruch nie jest za mocny albo za słaby.
