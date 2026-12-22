# Sample alerts

Every message here is **made up**. Never add a real one without replacing the names, account numbers,
balances and reference numbers first.

Each sample is a block separated by a blank line:

```
# what this sample shows
from: VM-TESTBK
text: Rs.320.00 debited from A/c XX1234 to SWIGGY on 05-01-26. Ref 000000000001
want: debit 320.00 | account 1234 | party SWIGGY | ref 000000000001
```

`want` is one of:
- `debit <amount>` or `credit <amount>`, then any of `account`, `party`, `ref`, `kind` (`ATM`, `REFUND`, `CARD_BILL`).
  A part left out must be missing from the result too.
- `ignored <REASON>`
- `review <REASON>`
