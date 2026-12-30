# Aus Microsoft To Do importieren

*[English](import-microsoft-to-do.md) · [Nederlands](import-microsoft-to-do.nl.md)*

Hole deine Listen und Aufgaben aus Microsoft To Do in Minnodo. Das machst du einmal, in deinem
Browser. In Microsoft To Do ändert sich nichts: Minnodo liest nur.

## Deine Listen importieren

1. Öffne Minnodo in Nextcloud, in deinem Browser. In der Android-App kannst du keinen Import starten.
2. Wähle unten links **Einstellungen**, dann **Importieren** und dann **Aus Microsoft To Do
   importieren**.
3. Du siehst einen Code. Wähle **Code kopieren** und danach **Seite öffnen**. Eine Seite von Microsoft
   öffnet sich in einem neuen Tab.
4. Gib dort den Code ein und melde dich mit dem Konto an, das du für Microsoft To Do benutzt. Microsoft
   fragt, ob die App deine Aufgaben lesen darf. Stimme zu.
5. Geh zurück zum Tab mit Minnodo. Nach ein paar Sekunden erscheinen deine Listen von selbst.
6. Wähle die Listen aus, die du möchtest. Schalte **Auch erledigte Aufgaben importieren** aus, wenn du
   nur die offenen möchtest.
7. Wähle **Importieren** und lass die Seite geöffnet, bis dort steht, dass der Import fertig ist.

Deine Aufgaben sind jetzt in Minnodo. In der Android-App erscheinen sie mit der nächsten
Synchronisierung.

## Was wird übernommen?

| Wird übernommen | Wird nicht übernommen |
|---|---|
| Listen und ihre Namen | Mein Tag |
| Aufgaben mit Notizen und Sternen | Gruppen von Listen |
| Fälligkeitsdaten und Wiederholungen | Designs |
| Schritte | Mit wem du eine Liste teilst und wem eine Aufgabe zugewiesen ist |
| Kategorien | Deine eigene Reihenfolge: Die älteste Aufgabe steht oben |
| Dateien | Die Liste der gekennzeichneten E-Mails |
| Erinnerungen, die noch kommen | Vergangene Erinnerungen |

Gut zu wissen:

- Deine Liste *Aufgaben* kommt in die Liste *Aufgaben*, die du schon hast. Jede andere Liste wird eine
  neue Liste.
- Eine geteilte Liste wird eine Liste nur für dich. Um sie wieder zu teilen, benutze **Liste teilen** in
  Minnodo. Lass eine Person die Liste importieren, sonst bekommt jede eine eigene Kopie.
- Kategorien können eine andere Farbe bekommen.
- Eine Wiederholung wie „am zweiten Dienstag des Monats“ wird monatlich. Prüfe das Datum dieser
  Aufgaben.

## Wenn etwas nicht klappt

**Ich sehe Importieren nicht in den Einstellungen.** Deine Administration muss es erst einschalten.
Schick ihr [diese Schritte](../nextcloud-app.md#microsoft-to-do) (auf Englisch).

**Der Code ist abgelaufen.** Du hast etwa 15 Minuten, um ihn einzugeben. Wähle **Erneut versuchen** für
einen neuen Code.

**Microsoft sagt, dass ich eine Genehmigung brauche, oder lehnt ab.** Das kann bei einem Konto deiner
Arbeit oder Schule passieren. Deine Organisation bestimmt, welche Apps deine Aufgaben lesen dürfen;
frag die IT-Abteilung.

**Der Import scheint stillzustehen.** Wenn Microsoft oder dein Server nicht antwortet, wartet Minnodo und
versucht es von selbst erneut. Das steht dann im Fenster. Lass die Seite offen.

**Der Import endete mit einem Fehler.** Wähle **Erneut versuchen**. Der Import geht dort weiter, wo er war.
Bei vielen Aufgaben oder Dateien musst du dich vielleicht zwischendurch erneut anmelden.

**Es fehlen Dateien.** Sie sind zu groß, passen nicht in deinen Speicherplatz für Anhänge oder konnten nicht abgerufen werden. Die Namen
stehen am Ende des Imports im Fenster. In Microsoft To Do kannst du sie noch holen.

**Ich habe das Fenster oder die Seite zu früh geschlossen.** Was schon importiert wurde, bleibt.
Importiere dieselben Listen erneut: Minnodo fügt hinzu, was noch fehlt.

**Kann ich eine Liste erneut importieren?** Ja. Aufgaben, die schon in Minnodo sind, bleiben, wie sie sind.
Spätere Änderungen in Microsoft To Do kommen also nicht mit. Importierte Aufgaben, die du in Minnodo
gelöscht hattest, kommen zurück.

**Ich habe Aufgaben doppelt.** Version 1.1.0 fügte bei jedem Import alles erneut hinzu. Bitte deine
Administration um eine neuere Version und importiere dieselbe Liste noch einmal, mit eingeschaltetem
**Auch erledigte Aufgaben importieren**. Das entfernt die doppelten Aufgaben. Eine doppelte Aufgabe, die
du geändert, erledigt oder zu Mein Tag hinzugefügt hast, bleibt; lösche sie selbst, wenn du sie nicht
brauchst.

## Deine Privatsphäre

- Du gibst dein Passwort nur auf der Seite von Microsoft ein. Minnodo sieht es nie.
- Dein Nextcloud-Server holt deine Aufgaben direkt bei Microsoft. Niemand ist dazwischen.
- Minnodo kann deine Aufgaben lesen, nicht ändern, und vergisst den Zugriff, sobald du das Fenster
  schließt.
- Microsoft kann die App in der Liste der Apps behalten, denen du Zugriff gegeben hast. Du kannst sie
  dort entfernen, in den Einstellungen deines Microsoft-Kontos.
