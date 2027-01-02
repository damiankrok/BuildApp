# Android 1442 — edycja od zewnątrz, chodnik od drzwi

Zgłoszenie OWNER-a po 1441: nie da się wejść w edycję domu od zewnątrz, widać same piętra; podjazd i chodnik stoją na początku
w złym miejscu.

## Przyczyny

- **Edycja.** Ekran edycji otwierał się z góry, dopóki ktoś nie wybrał „Cały dom”, a wybór „Z góry” był pamiętany także dla
  elementów przytrzymanych na całym domu. Przełącznik działa: kliknięty na emulatorze pokazuje cały dom i wybór zostaje.
- **Chodnik.** Kierunek wyjścia brał się z tego, czy taras leży przy krawędzi pudełka domu. Rama wysunięta przed taras albo taras
  skrócony wystarczały, żeby wyjście na wprost odpadło i chodnik wyszedł bokiem, przy podjeździe. Zmierzone na domu poglądowym:
  początek przesuwał się z (−1,31; 8,33) na (6,04; 7,18) i zmieniał kierunek z frontu na bok.
- **Podjazd.** W domu startowym i w pięciu sprawdzonych odmianach zaczyna się przy bramie garażu i idzie na wprost; osobnego
  błędu nie znalazłem. Chodnik wychodzący bokiem szedł tuż obok niego.

## Zmiany

- `PreviewViewModel.editFlat`: nowy klucz, domyślnie cały dom. `HouseEdit`: element przytrzymany edytuje się w widoku, w którym
  został przytrzymany.
- `PathAxis.from`: gdy coś sięga dalej niż taras, rozstrzyga wolne miejsce przed drzwiami według brył przy ziemi (`Footprint`),
  a nie pudełek wokół elementów.

## Sprawdzenia

- Testy aplikacji: 167 klas, 1409 testów, 0 błędów, 3 pominięte. Nowe przypadki chodnika w `SceneryTest`: element obok wyjścia go nie
  zawraca, element stojący na wprost drzwi tak.
- Dom poglądowy w pięciu odmianach (wysunięty balkon, skośny balkon, wysunięta rama, rama z balkonem, krótszy taras): chodnik
  zaczyna się na wprost drzwi, podjazd przy bramie.
- Emulator, kliknięcia w prawdziwe przyciski na czystych danych: menu → „Edytuj dom” otwiera cały dom.
