using System.ComponentModel.DataAnnotations;
using System.ComponentModel.DataAnnotations.Schema;

namespace asp_wallet.Models;

public interface IHasTimestamps
{
	DateTime CreatedAt { get; set; }
	DateTime UpdatedAt { get; set; }
}

public class BaseModel<T> : IHasTimestamps
{
	[Key, Column("id")]
	public T Id { get; set; } = default!;

	[DatabaseGenerated(DatabaseGeneratedOption.Identity), Column("created_at")]
	public DateTime CreatedAt { get; set; } = DateTime.UtcNow;

	[Column("updated_at")]
	public DateTime UpdatedAt { get; set; } = DateTime.UtcNow;
}
