"""Rebuild the offline split intent model with Python 3. No recordings or user data."""
from collections import defaultdict
from pathlib import Path
from random import Random

# Delexicalized input. P and N stand for a known person and a parsed amount.
intents = ("WITH", "ONLY", "EACH", "CUSTOM", "OWN", "OTHER")
corpus = set()
def add(label, phrases):
    for phrase in phrases:
        corpus.add((phrase, intents.index(label)))

for people in ("P", "P and P", "P P", "P P and P", "P and P and P"):
    for total in ("", "N ", "the bill ", "the last payment ", "this "):
        for verb in ("split ", "divide ", "share ", ""):
            for manner in ("", "evenly ", "equally "):
                stem = verb + total + manner
                add("WITH", [stem + link + people for link in ("with ", "between me ", "among me and ", "with me and ")])
                add("ONLY", [stem + link + people for link in ("between ", "among ", "just between ", "only between ")])
    for prefix in ("", "split N ", "out of N ", "i spent N ", "i paid N "):
        add("EACH", [prefix + words for words in (
            people+" owe me N each", people+" N each", "charge N each to "+people,
            "N per person for "+people, people+" each pay N", "give "+people+" N apiece",
            "N each for "+people, people+" should pay N each")])
        add("OWN", [prefix + words for words in (
            "my share is N split the rest between "+people, "keep N for me and divide the balance among "+people,
            "N is mine split the remaining with "+people, "i pay N the rest is for "+people,
            "between me and "+people+" N mine", "mine is N split the rest between "+people)])
        for verb in ("split", "divide", "share"):
            for equally in ("", " evenly", " equally"):
                add("WITH", [prefix+verb+" it"+equally+" with "+people,
                             prefix+verb+equally+" between me and "+people])
                add("ONLY", [prefix+verb+" it"+equally+" between "+people])
for start in ("", "split N ", "N ", "i paid N ", "out of N ", "from the last payment ", "give ", "charge "):
    for a in ("P N", "P owes me N", "N for P", "P pays N", "N to P", "P should pay N"):
        for b in ("", " and P N", " P N", " and N for P", " P owes me N", " P N P N"):
            for end in ("", " rest mine", " the rest is mine", " keep the balance for me"):
                add("CUSTOM", [start+a+b+end])
for obj in ("P", "P and P", "N", "N to P", "N with P"):
    add("OTHER", [a+obj for a in ("", "cancel ", "i owe ", "do not split ", "call ", "refund ", "send ", "please pay ")])
add("OTHER", ["P paid me N", "P gave me N", "split", "split N", "how much do i owe P", "my balance is N"])

def features(sentence):
    tokens = ["^"] + sentence.split() + ["$"]
    return sorted({" ".join(tokens[i:i+n]) for n in (1,2,3) for i in range(len(tokens)-n+1)})

# Multiclass margin perceptron with averaged weights. Quantize to hundredths.
rows = [(features(text), label) for text, label in sorted(corpus)]
rng = Random(177)
w = defaultdict(lambda:[0]*len(intents))
acc = defaultdict(lambda:[0]*len(intents))
last = defaultdict(int)
steps = 0
for epoch in range(14):
    rng.shuffle(rows)
    for xs,y in rows:
        steps += 1
        scores = [sum(w[x][k] for x in xs) for k in range(len(intents))]
        scores[y] -= 4
        bad = max(range(len(scores)),key=scores.__getitem__)
        if bad == y: continue
        for x in xs:
            for k,v in enumerate(w[x]): acc[x][k] += (steps-last[x])*v
            last[x] = steps
            w[x][y] += 1
            w[x][bad] -= 1
out = Path(__file__).resolve().parents[1]/"core/src/main/resources/split-context.tsv"
out.parent.mkdir(parents=True,exist_ok=True)
with out.open("w") as f:
    print(*intents,sep="\t",file=f)
    for x in sorted(w):
        weights = [round(100*(acc[x][k]+(steps-last[x])*v)/steps) for k,v in enumerate(w[x])]
        if any(weights): print(x,*weights,sep="\t",file=f)
print(len(rows),"training phrases",out.stat().st_size,"bytes")
