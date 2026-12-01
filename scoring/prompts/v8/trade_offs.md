CRITERION: TRADE-OFFS
Ask yourself: Does the map show what the solution costs, and who pays for it?

Scan the whole grid for costs of the product: what the team designs (the app and the service it runs), not what it helps people buy. Check each kind: for the user (effort, friction, lost convenience), for people (who is excluded or burdened), for the environment (energy, hardware, e-waste), for money (who pays, whose income falls), and technical (maintenance, complexity, privacy risk).

Work in two passes, then list at most 5 candidates:
- Pass 1, both sides: look through every cell for a gain and a cost of the same feature in the same cell. Signal words are "but", "while", "however", "yet", "at the cost of", or a saving and a new consumption side by side ("fewer trips; more phone charging"). Put each such cell into the list first, with both_sides true: cost is the words of the cost, gain the words of the gain, both from that one cell.
- Pass 2, other costs: add the strongest other costs of the product.

For each candidate, answer in this order:
1. cost: the cell and the exact words of the cost.
2. reason.
3. caused_by_product: does the product cause this cost? Test: would it exist without the product? If it would not exist without the product, caused_by_product is true. If it is the old problem the product solves, caused_by_product is false. Costs count even when uncertain ("may", "could") or written as risks to avoid ("avoid complex interfaces"), because the maps were made at the idea stage.
4. both_sides, gain: can you say "X gains ___, and because of that Y pays ___" with the map's own words? Both sides must be in the same cell as the cost, and the cost must come from the same thing that creates the gain ("going digital saves paper but uses server energy"); formatting doesn't matter. A cost the gain only reduces ("optimized onboarding reduces waste") doesn't count. Both sides can be people or goals. If true, gain is the words of the gain, from the same cell.
5. who_pays: who or what is harmed by the cost? A person or group ("couriers", "older workers"), the user themselves ("requires physical effort"), or a place. A pain point names the user group of its row. A requirement that shuts people out ("requires iOS 26+") names those who can't meet it. If the cell only names the resource used ("uses more energy"), write that resource.

Examples (invented, for contrast):
- old problem: in a digital forms app, "users lose paper forms". caused_by_product is false.
- cost of the product, only a resource: "the app uses more energy". caused_by_product is true, who_pays: energy.
- cost with who pays: "the app needs a smartphone, so passengers without one cannot book". who_pays: passengers without a smartphone.
- cost written as a risk to avoid: "avoid complex screens; drivers must keep their eyes on the road". who_pays: drivers.
- both sides, people: "faster delivery delights users, but pressures couriers into unsafe speeds and lower pay".
- both sides, two goals: "remote updates save technicians' travel, but keep servers running around the clock".
- both sides, same people: "streaks motivate learners, but may pressure them to practise when they are tired".
- both sides, written as a list: "fewer delivery trips; more phone charging for the tracking app". The saving and the cost come from the same feature.
- not both sides: "fast delivery" in the gains and "couriers report stress" in the social row. Different cells.
- not both sides: "optimized onboarding reduces the app's energy use". The gain only reduces the cost.

If the map shows no cost of the product, return an empty list.

Do not compute a score. The score is computed from your answers.
