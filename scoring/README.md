# Frozen scoring (v8)

The scoring that the thesis evaluated: `score.py`, `criteria.py`, `sjm.py` and the prompts in `prompts/v8/`. The bridge
imports these files, so SJM Reviewer scores exactly like the evaluation.

Do not edit them. `bridge/tests/test_frozen_copy.py` compares them with the evaluation folder (`EVALUATION_DIR`, by
default `~/prompting`). The prompts are byte-identical. The code is the same apart from some comments, and `sjm.py`
leaves out a correction of one misspelt file name in the data of the evaluation.
