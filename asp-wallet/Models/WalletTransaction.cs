using System.ComponentModel.DataAnnotations;
using System.ComponentModel.DataAnnotations.Schema;
using Microsoft.EntityFrameworkCore;

namespace asp_wallet.Models;

public enum WalletTransactionType : short
{
	Deposit = 1,
	OrderPayment = 2,
	OrderRefund = 3,
	SellerPayout = 4,
	Withdrawal = 5,
	ManualAdjustment = 6
}

public enum WalletTransactionDirection : short
{
	Credit = 1,
	Debit = 2
}

[Table("wallet_transactions")]
[Index(nameof(IdempotencyKey), IsUnique = true)]
public class WalletTransaction : BaseModel<Guid>
{
	[Required, Column("wallet_id")]
	public Guid WalletId { get; set; }

	[Required, Column("user_id")]
	public Guid UserId { get; set; }

	[Required, MaxLength(128), Column("idempotency_key")]
	public string IdempotencyKey { get; set; } = null!;

	[Column("type")]
	public WalletTransactionType Type { get; set; }

	[Column("direction")]
	public WalletTransactionDirection Direction { get; set; }

	[Column("amount", TypeName = "numeric(18,2)")]
	public decimal Amount { get; set; }

	[Column("balance_after", TypeName = "numeric(18,2)")]
	public decimal BalanceAfter { get; set; }

	[MaxLength(50), Column("reference_type")]
	public string ReferenceType { get; set; } = string.Empty;

	[MaxLength(100), Column("reference_id")]
	public string ReferenceId { get; set; } = string.Empty;

	[MaxLength(500), Column("description")]
	public string Description { get; set; } = string.Empty;

	public Wallet Wallet { get; set; } = null!;
}
