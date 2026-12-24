# BuildApp 1420 · Etap, „Gotowy dom”, całe ściany i uchwyty wzdłuż skosu

OWNER (z telefonu, trzy zrzuty): etap ustawiony ręcznie cofał się przy zmianie pogody, brakowało podglądu gotowego domu, ściana zaznaczała się kawałkami, start ścianki działowej trafiał w podłogę za ścianą, a okna i dachu nie dało się prowadzić wzdłuż skosu.

## Etapy

- Etap wybrany ręcznie zostaje po zamknięciu panelu i po zmianie pogody. Powrót następuje tylko z przycisku.
- Film budowy przerwany w połowie wraca do bieżącego stanu, bo nikt tego etapu nie wybrał.
- Dopóki dom nie jest pokazany w całości, na ekranie stoi przycisk **„Gotowy dom”**. „Stan budowy” prowadzi z powrotem.

## Cała ściana (`faces.ts`, cel `face:<ściana>`)

Model dzieli ścianę zewnętrzną na kondygnacje, a bok domu kończy się nogą ramy szczytowej. Dotknięcie wybiera teraz cały bok w jednej płaszczyźnie:

- obrys, długość, wysokość, wysunięcie i końce dotyczą całości,
- kolor i materiał obejmują wszystkie jej ściany, ich okładziny i nogi ramy z tego samego tynku,
- drugie dotknięcie w tym samym miejscu przechodzi do samej części.

Sprawdzone na wszystkich domach w aplikacji. W Marcówkach: front, tył, oba boki i ściana garażu wspólna z powrotem frontu. Boki garażu mają jedną ścianę, więc zostają zwykłą ścianą. Część ściany schowana za garażem nie wchodzi do boku.

## Ścianka działowa

- Początek i koniec są tam, gdzie palec dotyka tego, co widać: na ścianie albo na podłodze. Dach i sprzęty są pomijane.
- Ścianka może kończyć się w środku pokoju i może stać sama.
- Gdy koniec nie pasuje, początek zostaje, wystarczy wskazać inny koniec.
- Ścianki idą nadal równolegle do ścian domu.

## Okna

- **Dolna krawędź** ma własny uchwyt. Góra zostaje na miejscu.
- Okno skośne jedzie wzdłuż skosu i prostopadle do niego w niezmienionym kształcie. Okno stojące na podłodze zostaje na podłodze, a jego góra idzie po linii dachu.
- Górna krawędź pociągnięta po zmianie dachu układa się pod nowym kątem dachu i łapie linię 25 cm pod nim.

## Dach

- Przesuwa się wzdłuż kalenicy, w granicach swoich okapów szczytowych.
- Połać ma uchwyt prostopadły (cały dach w górę i w dół), a okap uchwyt wzdłuż spadku.

## Uchwyty jak w edytorze 3D

Obok magnesu, gdy element ma skos, stoi przełącznik: wzdłuż skosu albo poziomo i pionowo. Wybór jest pamiętany. Element przesuwany w dwóch kierunkach ma strzałki; każda prowadzi tylko w swoim kierunku.

## Styki ścian i podłoga (uwagi z telefonu w trakcie prac)

- Koniec ściany szedł co 5 cm i stawał 1–9 cm przed sąsiednią. Teraz dosunięta ściana staje na styk; tak samo ścianka przesuwana w bok.
- Wyjątek: gdy na wprost jest okno albo drzwi, ściana zatrzymuje się przed nimi (11 miejsc w sześciu domach).
- W samym projekcie ścianki były odczytane z rysunku o 1,5–4 cm za krótko i światło przechodziło przez styk. Rysowane są do ściany (`hairlines.ts`), wymiary w modelu zostają ze źródła. Sceny domów przeliczono od nowa.
- Po usuniętym kominie, ściance albo drzwiach podłoga pokoju przechodzi przez to miejsce (`floorsClosed`). Wcześniej było widać goły strop w innym kolorze.

## Start aplikacji

Każde uruchomienie otwiera dom w wyglądzie kinowym, przy czystym niebie w południe. Wygląd i pogoda zmienione w trakcie obowiązują do zamknięcia aplikacji.

## Sprawdzenie

- Silnik edycji: wszystkie testy na sześciu domach, w tym każdy uchwyt do końca zakresu i z powrotem.
- Aplikacja: 1224 testy JVM (4 pominięte) i lint bez błędów.
- Na emulatorze obejrzano: wybór całej ściany i jej części, strzałki i ciągnięcie okna wzdłuż dachu, przełącznik układu, etap zostający po zamknięciu panelu, „Gotowy dom”.
- Nie obejrzano na ekranie: rysowania ścianki działowej, styków ścian i podłogi po kominie oraz startu w trybie kinowym (sprawdzają je testy).
