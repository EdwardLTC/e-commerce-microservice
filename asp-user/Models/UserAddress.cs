using System.ComponentModel.DataAnnotations;
using System.ComponentModel.DataAnnotations.Schema;

namespace asp_user.Models;

[Table("user_addresses")]
public class UserAddress : BaseModel<Guid>
{
	[Required, Column("user_id")]
	public Guid UserId { get; set; }

	[MaxLength(50), Column("label")]
	public string Label { get; set; } = "Home";

	[Required, MaxLength(120), Column("recipient_name")]
	public string RecipientName { get; set; } = null!;

	[Required, MaxLength(20), Column("phone_number")]
	public string PhoneNumber { get; set; } = null!;

	[Required, MaxLength(10), Column("country_code")]
	public string CountryCode { get; set; } = "VN";

	[Required, MaxLength(100), Column("province")]
	public string Province { get; set; } = null!;

	[Required, MaxLength(100), Column("district")]
	public string District { get; set; } = null!;

	[MaxLength(100), Column("ward")]
	public string Ward { get; set; } = string.Empty;

	[Required, MaxLength(255), Column("street_line")]
	public string StreetLine { get; set; } = null!;

	[MaxLength(20), Column("postal_code")]
	public string PostalCode { get; set; } = string.Empty;

	[Column("is_default_shipping")]
	public bool IsDefaultShipping { get; set; }

	[Column("is_default_billing")]
	public bool IsDefaultBilling { get; set; }

	public User User { get; set; } = null!;
}
