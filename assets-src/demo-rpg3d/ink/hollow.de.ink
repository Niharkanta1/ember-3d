// hollow.ink in German: the same knots and choices.
EXTERNAL flag(name)
EXTERNAL setFlag(name, value)
EXTERNAL count(item)
EXTERNAL give(item, n)
EXTERNAL take(item, n)
EXTERNAL quest(id)
EXTERNAL startQuest(id)
EXTERNAL advance(id, stage)
EXTERNAL trade()
EXTERNAL sleep()
VAR rumour = false
-> END

=== miller ===
{ flag("lantern.back"):
    Oswin: Die Laterne hängt wieder an der Mühle. Ich lasse sie jetzt die ganze Nacht brennen. #anim:Cheer
    Oswin: Wenn du Mehl brauchst oder einen Freund: Du kennst den Weg. #leave
    -> END
}
{ flag("lantern.kept"):
    Oswin: Nichts, hast du gesagt. Nun ja. Mit alten Geschichten mahlt man kein Korn.
    Oswin: Einen guten Tag noch. #leave
    -> END
}
{ quest("lantern") == "OPEN":
    -> back
}
{ miller == 1:
    Oswin: Vorsicht, die Flügel halten für Fremde nicht an. Oswin heiße ich, und das ist meine Mühle.
- else:
    Oswin: Du schon wieder. Noch immer kein Licht an meiner Tür, wie du siehst.
}
Oswin: Die Laterne meiner Großmutter ist fort. Sie brauchte nie Öl, und sie ging nie aus. #shot:close
Oswin: Etwas hat sie in die alte Gruft geschleppt, nördlich vom Tor.
+ [Ich hole sie zurück.]
    ~ startQuest("lantern")
    Oswin: Das würdest du? Dann nimm diese Münzen und geh zum Schmied, bevor du dort hinabsteigst.
    ~ give("coin", 20)
    Oswin: Und gib auf die Knochen acht. Sie bleiben nicht, wo man sie hinlegt.
+ [Was ist so besonders an ihr?]
    Oswin: Wer sie trägt, verliert den Weg nicht. Das hat sie immer gesagt.
    Oswin: Ich schliefe besser, wenn sie an meiner Tür hinge.
    ++ [Ich werde sie suchen.]
        ~ startQuest("lantern")
        ~ give("coin", 20)
        Oswin: Hab Dank. Hier sind ein paar Münzen. Bram, der Schmied, hat Klingen.
    ++ [Ich denke darüber nach.]
        Oswin: Tu das. Die Gruft läuft nicht weg. #leave
+ [Das geht mich nichts an.]
    Oswin: Nein. Das tut es wohl nicht. #leave
- -> END

= back
{ count("lantern") == 0:
    Oswin: Die Gruft liegt hinter dem Nordtor. Folge der Straße, und geh nicht ohne Klinge. #leave
    -> END
}
Oswin: Du bist zurück! Hast du sie gefunden? Sag, dass du sie gefunden hast. #shot:close
+ [Hier ist deine Laterne.]
    ~ take("lantern", 1)
    ~ setFlag("lantern.back", true)
    Oswin: Sie brennt noch. Nach all der Zeit, sie brennt noch! #anim:Cheer
    Oswin: Nimm das, bitte. Und was das Dorf hat, das teilt es mit dir.
+ [Ich habe nichts gefunden.]
    ~ setFlag("lantern.kept", true)
    ~ advance("lantern", "keep")
    Oswin: Nichts? Aber das Licht an deinem ... nein. Nein, natürlich.
    Oswin: Dann ist sie fort. Danke, dass du es versucht hast.
+ [Noch nicht.]
    Oswin: Lass dir Zeit. Komm nur heil wieder. #leave
- -> END

=== smith ===
{ flag("lantern.back"):
    Bram: Oswin redet nur noch von dir. Deine Klinge schärfe ich umsonst, wenn es sein muss.
}
{ flag("lantern.kept"):
    Bram: Ein seltsames Licht trägst du da. An deiner Stelle ließe ich es unter dem Mantel.
}
{ not flag("lantern.back") && not flag("lantern.kept"):
    { smith == 1:
        Bram: Achte auf die Glut. Ich bin Bram. Was aus Eisen ist, habe ich gemacht.
    - else:
        Bram: Na, wieder am Feuer?
    }
}
+ [Zeig mir, was du hast.]
    Bram: Schau dich um, aber lass dir nichts auf die Füße fallen.
    ~ trade()
+ { quest("lantern") == "OPEN" } [Was weißt du über die Gruft?]
    Bram: Dreierlei Knochen gehen dort um. Die kleinen kommen in Scharen, die Schützen halten sich fern.
    Bram: Und ganz unten steht der Wächter. Tritt ihm nicht ohne Schild entgegen. #shot:close
    ~ rumour = true
+ [Leb wohl.]
    Bram: Halt die Schneide trocken. #leave
- -> END

=== innkeeper ===
{ flag("lantern.back"):
    Hedda: Wer hinabstieg und wieder heraufkam! Heute trinken alle auf dich.
}
{ flag("lantern.kept"):
    Hedda: Oswin hat gestern seine Suppe stehen lassen. Setz dich, wohin du willst.
}
{ quest("herbs"):
- "UNKNOWN":
    Hedda: Willkommen in der Goldenen Kelle. Ich bin Hedda, und mein Eintopf schmeckt nach nichts.
    Hedda: Drei Bund Mondraute würden helfen. Sie wächst am Rand des Dorfes.
    + [Ich pflücke welche.]
        ~ startQuest("herbs")
        Hedda: Blaue Köpfe, silberne Blätter. Du kannst sie nicht verfehlen.
        -> END
    + [Ein andermal.]
        -> more
- "OPEN":
    { count("herb") >= 3:
        Hedda: Rieche ich da Mondraute?
        + [Hier, drei Bund.]
            ~ take("herb", 3)
            ~ setFlag("herbs.given", true)
            Hedda: Das nenne ich einen Eintopf! Nimm zwei Schalen, und das hier für deine Mühe. #anim:Cheer
            -> END
        + [Noch nicht.]
            -> more
    - else:
        Hedda: Noch keine Mondraute? Such dort, wo das Gras an die Felsen stößt.
    }
- else:
    Hedda: Dank dir verkauft sich der Eintopf von selbst.
}
-> more

= more
+ { count("coin") >= 5 } [Eine Schale Eintopf. (5 Münzen)]
    ~ take("coin", 5)
    ~ give("stew", 1)
    Hedda: Heiß und dick. Iss ihn, wenn es wehtut.
+ [Ein Bett bis zum Morgen.]
    Hedda: Die Leiter hinauf, zweite Tür. Ich wecke dich um sieben.
    ~ sleep()
+ [Leb wohl.]
    Hedda: Pass auf die Stufe auf. #leave
- -> END

=== herbs ===
{ flag("lantern.back"):
    Ysolde: Ein Licht kehrt heim, und die Krähen schweigen. Ich dachte nicht, dass ich das noch erlebe. #leave
    -> END
}
{ flag("lantern.kept"):
    Ysolde: Ich sehe es durch deinen Mantel, Kind. Es brennt für den, der es hält, und wärmt sonst niemanden. #shot:close
    Ysolde: Du hast gewählt. Ich sage ihm nichts. #leave
    -> END
}
{ quest("herbs") == "OPEN":
    Ysolde: Mondraute? Hinter der Mühle, über dem Feld und bei dem alten Baum am Tor. Lass die Wurzeln drin.
- else:
    Ysolde: Salbei, Schafgarbe, etwas Eisenhut. Leck dir nicht die Finger ab.
}
+ { quest("lantern") == "OPEN" } [Erzähl mir von der Laterne.]
    Ysolde: Sie wurde gemacht, um die Toten zu führen. Die Müllersleute haben sie nur geborgt. #shot:close
    Ysolde: Gib sie ihm zurück, oder behalte sie für das Dunkel. Sie brennt so oder so. Das Dorf nicht.
+ [Leb wohl.]
    Ysolde: Geh leise. #leave
- -> END

=== farmer ===
{ flag("lantern.back"):
    Tam: Nachts sehe ich vom Feld aus wieder die Mühle. Das macht die Abende kürzer. #leave
    -> END
}
{ flag("lantern.kept"):
    Tam: Es heißt, die Gruft war leer. Komisch. Die Krähen landen dort noch immer nicht. #leave
    -> END
}
{ farmer == 1:
    Tam: Tam. Das ist mein Feld, und das sind meine Rüben. Geh bitte außen herum.
- else:
    Tam: Gehst du noch um die Rüben herum? Gut.
}
{ quest("lantern") == "OPEN":
    Tam: Zur Gruft? Durch das Nordtor und immer die Straße entlang. Ich ginge nicht. #leave
- else:
    Tam: Hier war es einmal heller. Der Müller hatte eine Laterne. #leave
}
-> END

=== baker ===
{ flag("lantern.back"):
    Marta: Für dich kostet ein Brötchen heute nichts. Morgen auch nicht! #anim:Cheer
    -> END
}
{ flag("lantern.kept"):
    Marta: Ein Brötchen, eine Münze. Wie für alle. #leave
    -> END
}
Marta: Frische Brötchen! Na ja, heute früh frisch. Ich bin Marta, und der Wirbelwind da drüben ist Pip.
{ quest("lantern") == "OPEN":
    Marta: Wenn du da hinuntergehst, iss vorher. Heddas Eintopf schließt jede Wunde. #leave
- else:
    Marta: Wenn du Pip am Tor siehst, schick ihn heim. #leave
}
-> END

=== guard ===
{ flag("lantern.back"):
    Rolf: Keine Knochen mehr auf der Straße, seit du dort unten warst. Vielleicht setze ich mich sogar hin. #leave
    -> END
}
{ flag("lantern.kept"):
    Rolf: Jemand muss jetzt nach Einbruch der Dunkelheit an der Mühle stehen. Rate, wer. #leave
    -> END
}
Rolf: Halt! ... Nein, geh weiter. Ich sage es nur gern.
{ quest("lantern"):
- "OPEN":
    Rolf: Die Gruft liegt an dieser Straße, im Fels. Ein Hieb holt sie von den Füßen, und ein Schild hält dich auf deinen.
    { rumour:
        Rolf: Und wenn du dem Wächter begegnest: Roll dich weg, wenn er die Arme hebt. #shot:close
    }
- else:
    Rolf: Rolf, die Wache. Die ganze. Es gibt nur mich.
}
-> END

=== child ===
{ flag("lantern.back"):
    Pip: Du hast den Wächter besiegt! Hat er KLACK gemacht? Ich wette, er hat KLACK gemacht! #anim:Cheer
    Pip: Oswin lässt mich jetzt die Laterne anzünden. Sie brennt immer schon, aber er lässt mich. #leave
    -> END
}
{ flag("lantern.kept"):
    Pip: Hattest du Angst? Mir kannst du es sagen. Ohne Licht ginge ich da nicht hin. #leave
    -> END
}
{ child == 1:
    Pip: Ich bin Pip und fast neun und kann lauter schreien als Rolf.
- else:
    Pip: Willst du mich schreien hören? Marta sagt, ich darf nicht.
}
+ [Hast du eine Laterne gesehen?]
    Pip: Ein Knochenmann hat sie getragen! Nachts! Hinauf zu den Felsen! Keiner glaubt mir. #shot:close
    Pip: Glaubst DU mir?
    ++ [Ja.]
        Pip: HA! #anim:Cheer
    ++ [Hm.]
        Pip: Du wirst schon sehen. #leave
+ [Leb wohl.]
    Pip: TSCHÜSS! #leave
- -> END

=== function flag(name) ===
~ return false
=== function setFlag(name, value) ===
~ return false
=== function count(item) ===
~ return 0
=== function give(item, n) ===
~ return 0
=== function take(item, n) ===
~ return 0
=== function quest(id) ===
~ return "UNKNOWN"
=== function startQuest(id) ===
~ return false
=== function advance(id, stage) ===
~ return false
=== function trade() ===
~ return false
=== function sleep() ===
~ return false
