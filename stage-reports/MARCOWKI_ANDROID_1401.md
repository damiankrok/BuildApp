# Marcówki · światło ogrodowe i fala dachówek · Android 1401

## Próba na telefonie

- Wybierz **Kinowy → Pogoda i pora dnia → Noc**. Wróć do widoku całego domu, ustaw front lekko z boku. Porównaj skosy nad drewnem, wejście i bramę. Światła zewnętrzne działają również o zmierzchu, a w dzień gasną.
- Włącz **Żywy dom**. Wraz z otoczeniem pojawiają się oprawy przy chodniku i drzewach. Obejrzyj cały ogród z góry, potem przybliż dach. Zamknij menu i pozwól animacji działać przez kilkanaście sekund.
- W widoku statystyk zdejmij dach i zmień piętro. Oświetlenie zewnętrzne ustępuje w przekroju oświetleniu wnętrz. Po powrocie do całego domu nie powinny pozostawać podwójne oprawy.
- Wybierz **Szkło** w menu. W obu trybach zbliż model tak, aby krawędź dachu lub jasne okno przesuwało się pod dolnym panelem. Obserwuj rozmycie pod panelem oraz odkształcenie linii przy krawędzi. Odcień paneli pozostaje ten sam.

## Projekt i ograniczenia

Głównym akcentem jest światło wzdłuż dwóch skosów szczytu. Aplikacja oblicza pochylenia z geometrii drewnianej okładziny. Shader rozjaśnia jej powierzchnię, a natężenie maleje z odległością od skosu. Otwory pozostają wycięte przez geometrię. To przybliżenie ukrytej taśmy LED bez dodatkowych rzędów lamp i map cieni.

Oprawy korzystają z barwy 2700 K. Dwa źródła kierują światło w dół od spodu balkonu nad wejściem. Czarny kinkiet ma dwie wiązki. Po sprawdzeniu modelu poprawiono wybór płaszczyzny montażu, aby wysunięty filar garażu nie zasłaniał kinkietu. Trzy niskie słupki stoją naprzemiennie przy ścieżce. Dwa reflektory podświetlają drzewa od strony wejścia, obok kęp trawy. Pozostałe granice działki są ciemniejsze.

Położenia wynikają z geometrii i układu otoczenia. W tym wydaniu założono wejście i garaż skierowane na przód oraz rozpoznawalny szczyt z okładziną drewnianą. Inne bryły mogą dostać tylko część opraw. To dekoracje do wizualizacji, bez wpływu na model źródłowy, kosztorys i zaznaczanie. Łącznie przybywa najwyżej dziewięć reflektorów bez osobnych map cieni. Drobne prześwity i różnice jasności między telefonami są możliwe. Obudowy, klosze i trawy są grupowane według materiału. Zasoby powstają przy pierwszym użyciu i są zwalniane ze sceną.

Fala przechodzi po największej widocznej połaci pokrytej dachówkami. Pierwsze przejście zaczyna się po 12 sekundach aktywnego zegara „Żywego domu”, kolejne co 39 sekund. Trwa 2,55 s. Shader przesuwa istniejące dachówki wzdłuż ich normalnych. Nie uruchamia budowy dachu. Wejście w statystyki, przekrój, izolacja, ograniczenie ruchu oraz wstrzymanie animacji wyłączają efekt.

„Szkło na żywo” pobiera aktualny obraz widoku 3D z TextureView. Android 12 i nowsze stosują rozmycie GPU o promieniu 5 dp w warstwie o połowie rozdzielczości. Na Androidzie 13 i nowszych dochodzi załamanie obrazu przy krawędziach obsługiwane przez shader AGSL. W razie niedostępności załamania pozostaje rozmycie. Tryb oszczędny pomija filtr. Przełącznik dotyczy interfejsu. W tym wydaniu otrzymał krótkie objaśnienie. Nie zmieniano przezroczystości paneli ani szyb budynku.

## Weryfikacja

- Rewizja aplikacji `8282a33`. Zestaw JVM zakończył się wynikiem pozytywnym dla 744 testów, w tym 5 nowych. Pominięto 3 zadania generujące materiały porównawcze. Android Lint zgłosił 13 ostrzeżeń i żadnego błędu.
- Testy obejmują położenie światła względem drewna, montaż pod balkonem i na odsłoniętym filarze, rozmieszczenie słupków, kierunek reflektorów, poprawność trójkątów na trzech scenach i czas przejścia fali.
- Do oceny kompozycji użyto oddzielnego podglądu WebGL. Wczytano geometrię Marcówek, otoczenie, dachówki i rozmieszczenie świateł wyznaczone przez kod aplikacji. Materiały i ekspozycja w podglądzie są przybliżone. Próbę na emulatorze 5570 i S25 Ultra uniemożliwił brak połączenia. Jasność, płynność i obciążenie GPU w Filamencie wymagają oceny na urządzeniu.

## APK do oceny

Aplikacja **BuildPlan**, pakiet `com.buildplan.preview`, wersja `0.1401.0-owner`. Zweryfikowano podpisy czterech wariantów. Certyfikat ARM64 zgadza się z wydaniem 1400. Porównanie plików w `assets/` i `lib/` wykazało zmianę tylko dwóch materiałów Filament. Modele, analizator i biblioteki natywne zachowały poprzednie sumy kontrolne.

- Plik `BuildApp-1401-arm64.apk`, 54 135 256 bajtów.
- SHA-256 `fcc69d15bd0e3a389d757e7f7cab6883cf3867fc985b51e35d041d45392b1583`.
