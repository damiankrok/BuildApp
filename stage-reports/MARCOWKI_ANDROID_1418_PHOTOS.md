# 1418 PHOTOS: zdjęcia pod tynkiem

**Po co.** Właściciel fotografuje ścianę, póki widać przewody i rury, i wiesza zdjęcie na tej ścianie w modelu. Po latach,
przed wierceniem, przytrzymuje ścianę, otwiera zdjęcie, dotyka miejsca i czyta: „42 cm od lewego rogu, 110 cm od podłogi".

## Co jest

- **Dodawanie.** Panel przytrzymanego elementu ma wiersz „Zdjęcia": aparat telefonu albo wybór wielu zdjęć naraz. Bez nowych
  uprawnień. Zdjęcie jest obracane, zmniejszane do 3000 px i zapisywane od nowa, więc miejsce wykonania i reszta EXIF nie
  przechodzą; zostaje data. Notatka „dla kogo to zdjęcie" leży na dysku, więc zamknięcie aplikacji przy otwartym aparacie
  niczego nie gubi.
- **Zapis.** `files/photos/<klucz domu>/photos.json` i pliki obok. Uszkodzony spis jest odkładany, a zdjęcia wracają bez opisów.
  Usunięcie można cofnąć, dopóki stoi komunikat. Brak miejsca jest powiedziany wprost. Dom dostarczony pod nowym kluczem
  zabiera zdjęcia ze sobą (to samo `houseId`).
- **Mierzenie.** Cztery znaczniki z lupą na rogach ściany, okna, drzwi albo prostokąta o wpisanym rozmiarze. „Róg" to róg
  pokoju, w którym się stoi, a nie koniec ściany biegnącej za trzema pokojami. Podłoga bez wylewki: wpisuje się, o ile się
  podniesie. Każdy odczyt podaje błąd; narysowany przewód bliżej niż błąd i 5 cm to ostrzeżenie „Nie wierć".
  Źle ustawione znaczniki są odrzucane z powodem.
- **Przewody.** Linie w metrach ściany, z rodzajem i nazwą. Nowe znaczniki nie przesuwają ich na zdjęciu.
- **Na domu.** Znaczki na życzenie (⋮), a „Prześwietl" przyciemnia dom i kładzie wyprostowane zdjęcie na ścianie.
- **Przegląd.** Według pokoi, według rodzaju, szukanie w notatkach. „Bez elementu" zbiera zdjęcia, których ściany już nie ma;
  „Przenieś" wiesza je na elemencie przytrzymanym na domu.

## Decyzje

- Prześwietlenie rysuje Compose po rogach ściany, nie Filament: renderer zmienia teraz RUNTIME, a materiału nie dało się
  sprawdzić na urządzeniu. Ściana jest widoczna także zza innych ścian.
- Pod skosem wysokość ściany nie jest zgadywana: pole jest puste i trzeba ją zmierzyć.

## Czego nie sprawdzono

**Żadnego ekranu nie widziano narysowanego.** Maven Central przez cały czas odmawiał (429) pliku potrzebnego do rysowania poza
telefonem, a emulatora agent nie uruchamia. Układ, czcionka 1,3, 360 dp, poziom, aparat, wybór zdjęć i prześwietlenie czekają
na sprawdzenie na scalonej kompilacji. Rysowanie linii i mierzenie nie mają drogi dla TalkBack; znaczniki mają.

`PhotoImportDeviceTest` (4 testy: obrót, brak miejsca w pliku, plik dla aparatu, śmieci) jest skompilowany, ale nieuruchomiony.

Testy na komputerze: 1055, bez błędów, 47 nowych (lica ścian wszystkich dostarczonych domów, pomiar, spis, słowa). Lint: 0 błędów.
