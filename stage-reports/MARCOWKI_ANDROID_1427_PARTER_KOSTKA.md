# BuildApp 1427 · Parter ucięty na parterze, kostka robi falę

OWNER (ze zrzutem widoku „Parter”): po wybraniu parteru dom ma się przyciąć do parteru, bez wystających daszków; kostka do drzwi i do garażu ma robić falę jak taras, po dotknięciu i przy odśnieżaniu.

## Parter (`presentation/AtticStory.kt`, `SceneObject.storey`)
- Przyczyna: ramy szczytów i kominy należą w modelu do parteru, a sięgają dachu, więc zostawały całe.
- W widoku „Parter” kończą się na poziomie podłogi piętra, z zamkniętą górą. W innych widokach są całe. To ta sama siatka, rysowany jest inny jej odcinek.
- Razem z uciętą częścią znikają jej linie, śnieg na niej i dym z komina.
- Reguła jest ogólna: ściany, okładziny, ramy i kominy najniższej kondygnacji, które przechodzą ponad pół metra nad następną podłogę. Parterowe skrzydło z własnym dachem zostaje całe. Balustrada schodów zostaje.

## Fala na kostce (`presentation/WayRipple.kt`, `technical.mat` w odmianie GARDEN)
- Podjazd i ścieżka: każda kostka i płyta podskakuje osobno, fala idzie od domu do bramy, także po łuku. Do pięciu fal naraz.
- Fala idzie tam, gdzie czoło odśnieżania, więc to ona zrzuca śnieg.
- Dźwięk i wibracja jak na tarasie. Bez fali przy ograniczonym ruchu, w statystykach i podczas budowy ogrodzenia.
- Dotknięcie świecącej kostki w podjeździe nadal przełącza światło.

## Sprawdzenie
- Testy Androida: 1278, 0 błędów, 4 pominięte. Lint: 0 błędów, 49 ostrzeżeń.
- W aplikacji na emulatorze: „Parter” kończy dom na podłodze piętra, dotknięcie podjazdu daje falę. Oglądano pakiet zbudowany z tych samych zmian przed wymianą maszyny; pakiet końcowy zbudowano ponownie i nie uruchamiano go.
- W aplikacji nie obejrzano fali na ścieżce ani fali w trakcie odśnieżania; sprawdzają je tylko testy.
- Płynności na telefonie nie oceniano.
