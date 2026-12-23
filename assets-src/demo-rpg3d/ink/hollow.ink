// What the people of Brook Hollow say (F3-137). Each person's Talker names the knot. hollow.de.ink has the same knots.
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
    Oswin: The lantern hangs at the mill again. I leave it lit all night now. #anim:Cheer
    Oswin: If you ever need flour, or a friend, you know the way. #leave
    -> END
}
{ flag("lantern.kept"):
    Oswin: Nothing, you said. Well. One does not grind corn with old stories.
    Oswin: Good day to you. #leave
    -> END
}
{ quest("lantern") == "OPEN":
    -> back
}
{ miller == 1:
    Oswin: Careful, the sails do not stop for strangers. Oswin is the name, and this is my mill.
- else:
    Oswin: You again. Still no light at my door, as you can see.
}
Oswin: My grandmother's lantern is gone. It never needed oil, and it never went out. #shot:close
Oswin: Something carried it down into the old crypt, north of the gate.
+ [I will bring it back.]
    ~ startQuest("lantern")
    Oswin: You would? Then take these coins, and see the smith before you go down there.
    ~ give("coin", 20)
    Oswin: And mind the bones. They do not stay where one puts them.
+ [What is so special about it?]
    Oswin: Whoever carries it does not lose the way. That is what she used to say.
    Oswin: I would sleep better with it at my door.
    ++ [I will look for it.]
        ~ startQuest("lantern")
        ~ give("coin", 20)
        Oswin: Bless you. Here are some coins. Bram the smith has blades.
    ++ [I will think about it.]
        Oswin: Do. The crypt is not going anywhere. #leave
+ [Not my business.]
    Oswin: No. I suppose it is not. #leave
- -> END

= back
{ count("lantern") == 0:
    Oswin: The crypt is behind the northern gate. Follow the road, and do not go without a blade. #leave
    -> END
}
Oswin: You are back! Did you find it? Tell me you have found it. #shot:close
+ [Here is your lantern.]
    ~ take("lantern", 1)
    ~ setFlag("lantern.back", true)
    Oswin: It still burns. After all this time, it still burns! #anim:Cheer
    Oswin: Take this, please. And whatever the village has is yours to share.
+ [I found nothing.]
    ~ setFlag("lantern.kept", true)
    ~ advance("lantern", "keep")
    Oswin: Nothing? But that light on your ... no. No, of course.
    Oswin: Then it is gone. Thank you for trying.
+ [Not yet.]
    Oswin: Take your time. Only come back in one piece. #leave
- -> END

=== smith ===
{ flag("lantern.back"):
    Bram: Oswin has not stopped talking about you. Your blade is on the house, if it needs an edge.
}
{ flag("lantern.kept"):
    Bram: Odd light you carry there. I would keep it under my coat, were I you.
}
{ not flag("lantern.back") && not flag("lantern.kept"):
    { smith == 1:
        Bram: Mind the coals. I am Bram. If it is made of iron, I made it.
    - else:
        Bram: Back at the fire, are you?
    }
}
+ [Show me what you have.]
    Bram: Look, but do not drop anything on your feet.
    ~ trade()
+ { quest("lantern") == "OPEN" } [What do you know of the crypt?]
    Bram: Three kinds of bones walk there. The small ones come in numbers, the archers keep away from you.
    Bram: And at the bottom stands the Warden. Do not meet that one without a shield. #shot:close
    ~ rumour = true
+ [Goodbye.]
    Bram: Keep the edge dry. #leave
- -> END

=== innkeeper ===
{ flag("lantern.back"):
    Hedda: The one who went down and came up again! Everybody drinks to you tonight.
}
{ flag("lantern.kept"):
    Hedda: Oswin did not finish his soup yesterday. Sit where you like.
}
{ quest("herbs"):
- "UNKNOWN":
    Hedda: Welcome to the Golden Ladle. I am Hedda, and my stew has no taste.
    Hedda: Three bunches of moonwort would do it. It grows at the edge of the village.
    + [I will pick some.]
        ~ startQuest("herbs")
        Hedda: Blue heads, silver leaves. You cannot miss it.
        -> END
    + [Another time.]
        -> more
- "OPEN":
    { count("herb") >= 3:
        Hedda: Is that moonwort I smell?
        + [Here, three bunches.]
            ~ take("herb", 3)
            ~ setFlag("herbs.given", true)
            Hedda: Now that is a stew! Take two bowls, and this for your trouble. #anim:Cheer
            -> END
        + [Not yet.]
            -> more
    - else:
        Hedda: No moonwort yet? Look where the grass meets the rocks.
    }
- else:
    Hedda: Thanks to you, the stew sells itself.
}
-> more

= more
+ { count("coin") >= 5 } [A bowl of stew. (5 coins)]
    ~ take("coin", 5)
    ~ give("stew", 1)
    Hedda: Hot and thick. Eat it when it hurts.
+ [A bed until the morning.]
    Hedda: Up the ladder, second door. I will wake you at seven.
    ~ sleep()
+ [Goodbye.]
    Hedda: Mind the step. #leave
- -> END

=== herbs ===
{ flag("lantern.back"):
    Ysolde: A light goes home, and the crows are quiet. I did not think I would see that again. #leave
    -> END
}
{ flag("lantern.kept"):
    Ysolde: I can see it through your coat, child. It burns for whoever holds it, and it warms nobody else. #shot:close
    Ysolde: You chose. I will not tell him. #leave
    -> END
}
{ quest("herbs") == "OPEN":
    Ysolde: Moonwort? Behind the mill, above the field, and one by the old pine near the gate. Leave the roots in.
- else:
    Ysolde: Sage, yarrow, a little wolfsbane. Do not lick your fingers.
}
+ { quest("lantern") == "OPEN" } [Tell me about the lantern.]
    Ysolde: It was made to lead the dead. The miller's people only borrowed it. #shot:close
    Ysolde: Give it back to him, or keep it for the dark. It will burn either way. The village will not.
+ [Goodbye.]
    Ysolde: Walk softly. #leave
- -> END

=== farmer ===
{ flag("lantern.back"):
    Tam: I can see the mill from the field at night again. Makes the evenings shorter. #leave
    -> END
}
{ flag("lantern.kept"):
    Tam: They say the crypt was empty. Funny. The crows still will not land there. #leave
    -> END
}
{ farmer == 1:
    Tam: Tam. That is my field, and those are my turnips. Please walk round them.
- else:
    Tam: Still walking round the turnips? Good.
}
{ quest("lantern") == "OPEN":
    Tam: To the crypt? You go through the northern gate and keep to the road. I would not. #leave
- else:
    Tam: It was brighter here once. The miller had a lantern. #leave
}
-> END

=== baker ===
{ flag("lantern.back"):
    Marta: For you a bun costs nothing today. Nor tomorrow! #anim:Cheer
    -> END
}
{ flag("lantern.kept"):
    Marta: One bun, one coin. As for everybody. #leave
    -> END
}
Marta: Fresh buns! Well, fresh this morning. I am Marta, and that whirlwind over there is Pip.
{ quest("lantern") == "OPEN":
    Marta: If you go down there, eat first. Hedda's stew closes every wound. #leave
- else:
    Marta: If you see him near the gate, send him home. #leave
}
-> END

=== guard ===
{ flag("lantern.back"):
    Rolf: No bones on the road since you were down there. I might even sit down. #leave
    -> END
}
{ flag("lantern.kept"):
    Rolf: Somebody has to stand at the mill now, after dark. Guess who. #leave
    -> END
}
Rolf: Halt! ... No, go on. I only like to say it.
{ quest("lantern"):
- "OPEN":
    Rolf: The crypt is up this road, in the rock. A swing takes them off their feet, and a shield saves you yours.
    { rumour:
        Rolf: And if you meet the Warden: roll when he lifts his arms. #shot:close
    }
- else:
    Rolf: Rolf, the guard. All of it. There is only me.
}
-> END

=== child ===
{ flag("lantern.back"):
    Pip: You beat the Warden! Did he go CLACK? I bet he went CLACK! #anim:Cheer
    Pip: Oswin lets me light the lantern now. It is always lit already, but he lets me. #leave
    -> END
}
{ flag("lantern.kept"):
    Pip: Were you scared? You can tell me. I would not go there without a light. #leave
    -> END
}
{ child == 1:
    Pip: I am Pip and I am nearly nine and I can shout louder than Rolf.
- else:
    Pip: Do you want to hear me shout? Marta says I may not.
}
+ [Have you seen a lantern?]
    Pip: A bone man carried it! At night! Up to the rocks! Nobody believes me. #shot:close
    Pip: Do YOU believe me?
    ++ [I do.]
        Pip: HA! #anim:Cheer
    ++ [Hm.]
        Pip: You will see. #leave
+ [Goodbye.]
    Pip: BYE! #leave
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
