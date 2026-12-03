using System.ComponentModel.DataAnnotations;
using System.ComponentModel.DataAnnotations.Schema;
using Microsoft.EntityFrameworkCore;

namespace asp_user.Models;

public enum UserAccountStatus : short
{
	Active = 1,
	Suspended = 2,
	Banned = 3,
	Deactivated = 4
}

[Table("users"), Index(nameof(Email), IsUnique = true)]
public class User : BaseModel<Guid>
{
	[Required, MaxLength(255), EmailAddress, Column("email")]
	public string Email { get; set; } = null!;

	[MaxLength(20), Column("phone_number")]
	public string? PhoneNumber { get; set; }

	[Required, MaxLength(int.MaxValue), Column("password")]
	public string Password { get; set; } = null!;

	[MaxLength(120), Column("name")]
	public string Name { get; set; } = string.Empty;

	[MaxLength(1024), Column("avatar_url")]
	public string? AvatarUrl { get; set; }

	[Column("status")]
	public UserAccountStatus Status { get; set; } = UserAccountStatus.Active;

	[Column("email_verified_at")]
	public DateTime? EmailVerifiedAt { get; set; }

	[Column("phone_verified_at")]
	public DateTime? PhoneVerifiedAt { get; set; }

	[Column("last_login_at")]
	public DateTime? LastLoginAt { get; set; }

	[Column("deleted_at")]
	public DateTime? DeletedAt { get; set; }

	public ICollection<UserAddress> Addresses { get; set; } = new List<UserAddress>();
	public SellerProfile? SellerProfile { get; set; }
}
