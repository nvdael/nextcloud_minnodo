# Importeren uit Microsoft To Do

*[English](import-microsoft-to-do.md) · [Deutsch](import-microsoft-to-do.de.md)*

Haal je lijsten en taken uit Microsoft To Do naar Minnodo. Dat doe je één keer, in je browser. In
Microsoft To Do verandert niets: Minnodo leest alleen.

## Je lijsten importeren

1. Open Minnodo in Nextcloud, in je browser. In de Android-app kun je geen import starten.
2. Kies linksonder **Instellingen**, dan **Importeren** en dan **Importeren uit Microsoft To Do**.
3. Je ziet een code. Kies **Code kopiëren** en daarna **Pagina openen**. Er opent een pagina van
   Microsoft in een nieuw tabblad.
4. Vul daar de code in en meld je aan met het account dat je voor Microsoft To Do gebruikt. Microsoft
   vraagt of de app je taken mag lezen. Ga akkoord.
5. Ga terug naar het tabblad met Minnodo. Na een paar seconden verschijnen je lijsten vanzelf.
6. Kies de lijsten die je wilt. Zet **Ook voltooide taken importeren** uit als je alleen de open taken
   wilt.
7. Kies **Importeren** en houd de pagina open tot er staat dat de import klaar is.

Je taken staan nu in Minnodo. In de Android-app verschijnen ze bij de volgende synchronisatie.

## Wat gaat er mee?

| Gaat mee | Gaat niet mee |
|---|---|
| Lijsten en hun namen | Mijn dag |
| Taken, met notities en sterren | Groepen van lijsten |
| Vervaldatums en herhalingen | Thema's |
| Stappen | Met wie je een lijst deelt en aan wie een taak is toegewezen |
| Categorieën | Je eigen volgorde: de oudste taak komt bovenaan |
| Bestanden | De lijst met gemarkeerde e-mail |
| Herinneringen die nog komen | Herinneringen die al zijn geweest |

Goed om te weten:

- Je lijst *Taken* komt in de lijst *Taken* die je al hebt. Elke andere lijst wordt een nieuwe lijst.
- Een gedeelde lijst wordt een lijst van jou alleen. Wil je hem weer delen, gebruik dan **Lijst delen**
  in Minnodo. Laat één persoon de lijst importeren, anders krijgt ieder een eigen kopie.
- Categorieën kunnen een andere kleur krijgen.
- Een herhaling als "de tweede dinsdag van de maand" wordt maandelijks. Controleer de datum van die taken.

## Als er iets misgaat

**Ik zie Importeren niet in de instellingen.** Je beheerder moet het eerst aanzetten. Stuur je
beheerder [deze stappen](../nextcloud-app.md#microsoft-to-do) (in het Engels).

**De code is verlopen.** Je hebt ongeveer 15 minuten om hem in te vullen. Kies **Opnieuw proberen**
voor een nieuwe code.

**Microsoft zegt dat ik goedkeuring nodig heb, of weigert.** Dat kan gebeuren met een account van je
werk of school. Je organisatie bepaalt welke apps je taken mogen lezen; vraag het de IT-afdeling.

**De import lijkt stil te staan.** Als Microsoft of je server niet antwoordt, wacht Minnodo even en
probeert het vanzelf opnieuw. Dat staat dan in het venster. Houd de pagina open.

**De import stopte met een fout.** Kies **Opnieuw proberen**. De import gaat verder waar hij was. Bij veel
taken of bestanden moet je je misschien halverwege opnieuw aanmelden.

**Er ontbreken bestanden.** Ze zijn te groot, passen niet in je ruimte voor bijlagen of konden niet worden opgehaald. De namen staan
aan het einde van de import in het venster. In Microsoft To Do kun je ze nog ophalen.

**Ik heb het venster of de pagina te vroeg gesloten.** Wat al was geïmporteerd, blijft staan.
Importeer dezelfde lijsten opnieuw: Minnodo voegt toe wat er nog ontbreekt.

**Kan ik een lijst opnieuw importeren?** Ja. Taken die al in Minnodo staan, blijven zoals ze zijn. Latere
wijzigingen in Microsoft To Do komen dus niet mee. Geïmporteerde taken die je in Minnodo had
verwijderd, komen terug.

**Ik heb taken dubbel.** Versie 1.1.0 voegde bij elke import alles opnieuw toe. Vraag je beheerder om een
nieuwere versie en importeer dezelfde lijst nog een keer, met **Ook voltooide taken importeren** aan. Dat
verwijdert de dubbele taken. Een dubbele taak die je hebt gewijzigd, voltooid of in Mijn dag hebt
gezet, blijft staan; verwijder die zelf als je hem niet nodig hebt.

## Je privacy

- Je vult je wachtwoord alleen in op de pagina van Microsoft. Minnodo ziet het nooit.
- Je Nextcloud-server haalt je taken rechtstreeks op bij Microsoft. Er zit niemand tussen.
- Minnodo kan je taken lezen, niet wijzigen, en vergeet de toegang zodra je het venster sluit.
- Microsoft kan de app in de lijst houden met apps die je toegang hebt gegeven. Je kunt hem daar
  verwijderen, in de instellingen van je Microsoft-account.
