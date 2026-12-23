# 1418 SOUND: dźwięki i ptaki

**Po co.** Właściciel: „dźwięk UI oraz w tle wiatru, ptaszki latające po tym świecie, dźwięki budowania domu przy animacjach,
dachówki, okien, drzwi, bramy, drzewek, deszczu, śniegu, w nocy świerszcze, ale nie w zimie".

## Co słychać

- **Świat, cicho pod wszystkim:** wiatr (siła z pogody, wyżej i cieniej przy brzegu wyspy), deszcz (krople blisko domu, szum
  z daleka), śnieg (prawie nic, a wiatr przytłumiony), wodospady głośniejsze przy brzegu, w dzień ptaki, w ciepłą suchą noc
  bez śniegu świerszcze, czasem puszczyk. Wszystko przechodzi jedno w drugie w kilka sekund.
- **Dom:** okno, drzwi, brama garażowa, furtka i brama wjazdowa, każde z klamką albo silnikiem i domknięciem wtedy, gdy skrzydło
  dojeżdża. Dachówki klekoczą razem z grzbietem fali; pod śniegiem głucho i ze zsuwem, w deszczu z pluskiem.
- **Budowa:** kopanie, beton, bloczki, więźba, łaty, dachówki, deski, zaprawa, płot, trawnik, w rytmie samej animacji. Po edycji
  domu to samo.
- **Ogród i działka:** podniesienie, posadzenie i usunięcie rośliny, kliknięcia przesuwanego płotu.
- **Aplikacja:** półka na miejscu, wybrany wygląd, klawisz, zapisany koszt, cofnięcie, odmowa, lampa, a w edytorze domu
  przyciągnięcie do linii. Po przyjętej zmianie słychać, jak zmieniony element staje na swoim miejscu.
- **⋮ → „Dźwięki":** wyłącznik, „Świat i dom", „Dotknięcia". Na początku włączone i ciche. Gdy jest cicho mimo włączenia, panel mówi dlaczego.

Testy na komputerze: 1186, bez błędów, 26 nowych. Lint: 0 błędów. APK się buduje.

Wszystkie 131 plików (1,6 MB) policzył skrypt `apps/android/tools/sounds/make.py`; żadnego nagrania ani cudzej próbki.

**Maniery.** Nic przy wyciszonym telefonie lub wibracjach, w tle, przy zgaszonym ekranie; rozmowa ucisza natychmiast; przy cudzej
muzyce zostają same dotknięcia. Aplikacja nigdy nie prosi o „audio focus", więc nikomu nie przerwie ani nie ściszy.

## Ptaki

Jaskółki latem, wrony i sikory zimą, krążący myszołów, w nocy sowa, a latem nietoperze. Machają i szybują, pochylają się w skręcie, siadają
na kalenicy, płocie i drzewie, zrywają się po dotknięciu obok albo gdy ruszy fala. Znikają w ulewie, podczas budowy i edycji oraz przed
odpoczynkiem domu. Jedno rysowanie na gatunek. Przy wyłączonym „Żywym domu" i przy ograniczonym ruchu ptaków nie ma.

## Decyzje

- Krótkie dźwięki gra `SoundPool` (szybko po dotknięciu, nic nie kosztuje między nimi), tło jeden własny strumień z miksem: tylko on
  umie płynnie ściszyć, przytłumić i zapętlić bez trzasku, a w ciszy zasypia.
- Pogoda wybrana ręcznie nie ma daty: zima jest tam, gdzie jest śnieg. Przy pogodzie na żywo decyduje termometr i miesiąc.
- Dom, który sam się wietrzy, słychać co trzeci raz i cicho.
- Ptaki są o około połowę większe niż w naturze, inaczej z daleka ich nie widać.

## Czego nie sprawdzono

**Nikt nie słyszał tego przez telefon.** Sprawdzone są liczby i spektrogramy (głośność, obcięcia, szwy pętli) oraz próbka złożona na
komputerze z prawdziwego miksera i prawdziwych decyzji: `scratchpad/edit1418/sound/demo-*.mp3`. Barwa, głośność na głośniku S25 i opóźnienie
względem dotyku czekają na ucho. Odtwarzanie (`AppSound`) i strona „Dźwięki" w menu są skompilowane, ale nieuruchomione. Ptaki
widziano w prawdziwym rendererze poza telefonem (`scratchpad/edit1418/birds/`), nie na telefonie.
