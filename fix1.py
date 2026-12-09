import io
p="core/capture/src/test/kotlin/com/qmgrjx/ledger/core/capture/bill/BillImportCommitSummaryTest.kt"
s=io.open(p,encoding="utf-8").read()
old = s[s.index("<<<<<<< HEAD"):s.index(">>>>>>> 8208930")+len(">>>>>>> 8208930")]
new = """                    accountHint = "无账户",
                    rowCount = 50,
                    isTargetSide = false,
                    feeScaled = Money.parse("6418.09")!!.scaled,
                    // 50 rows say 无账户 but only 39 of them charge a fee, and the priced count is
                    // the fee-bearing subset: reading rowCount here said 50 repayments for 39.
                    feeRowCount = 39,
                    // What makes this group the stand-in payer's job rather than a missing account
                    // to create: 一木 wrote its sentinel, so nobody recorded a payer.
                    payerNotRecorded = true,
                ),
                BillImportUnmatchedAccount(
                    accountHint = "",
                    rowCount = 2,"""
s = s.replace(old, new)
io.open(p,"w",encoding="utf-8",newline="\n").write(s)
print("first conflict resolved")
