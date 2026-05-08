# Playtesti tagasiside

## Uldine mulje ja raskusaste

- Mang on praegu tervikuna liiga raske.
- Enemy'd leiavad mangija liiga kiiresti ules ja kipuvad "pileup'ima".
- Sanity susteem on liiga karm ja karistav.
- Sanity kadumine voiks olla margatavalt aeglasem.
- Flashlight-mangijal peaks olema mingi viis sanityt taastada.
- Voiks lisada `sanity station`-i voi sanity taastamiseks moeldud consumable'id.

## Kriitilised bugid

- `Level 2` muutub mida kauem mangida, seda aeglasemaks.
- `Level 2` on uldiselt bugine ja ebastabiilne.
- End zone'i minnes voib mangija sinna kinni jaada.
- `Level 3` voib kinni jaada, kui mangija sureb pressure plate'i ukse juures.
- Kui keycard oli eelmisest roundist olemas, avab see ka jargmise roundi uksi.
- Kui mangija quitib flashlight kaes, saab teine mangija samuti flashlighti; tagasi joinides on mangus kaks flashlighti.
- Relva pickupi jarel peaks pickup objekt mapilt kaduma, aga praegu jaab see alles voi nahtavale.
- Antidote crafting ei toota enam voi on mangust kadunud.

## Multiplayer ja vorguvead

- Kui mangija lahkub, laheb ekraanile "waiting for player" ja mang sisuliselt pausile.
- Tagasi joinides tekib vaga suur lag.
- `Level 3` muutub lagiseks ja bugiseks, kui mangijad liiguvad uksteisest liiga kaugele.
- Lobby ID ei ole mangu sees nahtav.
- Rolli vahetamiseks ei peaks uut lobby't looma.

## Pause ja UX

- Pause peaks olema lokaalne, mitte mangu tunnetust lohkuv.
- Kui mangija paneb pausi, voiks taustal siiski naha, mis maailmas toimub, mitte taielikku stopp-ekraani.

## Progress ja susteemid

- Restart level voiks viia checkpointi, mitte leveli algusesse.
- Autosave puudub.
- God mode ei kandu voi ei salvestu uude levelisse minnes.
- Parast rejoinimist ei vahene sanity oigesti, kui flashlight tootab.

## AI ja chase

- Chase'il peaks olema selge lopp-punkt.
- Praegu ajavad vastased mangijat liiga pikalt ja liiga kaugele taga.
