using System.ComponentModel.DataAnnotations;
using System.ComponentModel.DataAnnotations.Schema;
using Microsoft.EntityFrameworkCore;

namespace asp_wallet.Models;

public enum WalletAccountStatus : short
{
	Active = 1,
	Frozen = 2
}

[Table("wallets")]
[Index(nameof(UserId), IsUnique = true)]
public class Wallet : BaseModel<Guid>
{
	[Required, Column("user_id")]
	public Guid UserId { get; set; }

	[Required, MaxLength(3), Column("currency")]
	public string Currency { get; set; } = "VND";

	[Column("available_balance", TypeName = "numeric(18,2)")]
	public decimal AvailableBalance { get; set; } = 0m;

	[Column("pending_balance", TypeName = "numeric(18,2)")]
	public decimal PendingBalance { get; set; } = 0m;

	[Column("status")]
	public WalletAccountStatus Status { get; set; } = WalletAccountStatus.Active;

	[ConcurrencyCheck, Column("version")]
	public long Version { get; set; } = 0;

	public ICollection<WalletTransaction> Transactions { get; set; } = new List<WalletTransaction>();
}
