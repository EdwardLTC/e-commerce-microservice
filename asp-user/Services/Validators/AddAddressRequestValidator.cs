using asp_user.Attributes;
using Com.Ecommerce.Aspnet.User;
using FluentValidation;

namespace asp_user.Services.Validators;

[RegisterValidator]
public class AddAddressRequestValidator : AbstractValidator<AddAddressRequest>
{
	public AddAddressRequestValidator()
	{
		RuleFor(x => x.UserId).NotEmpty().Must(id => Guid.TryParse(id, out _)).WithMessage("UserId must be a valid UUID");
		RuleFor(x => x.RecipientName).NotEmpty().MaximumLength(120);
		RuleFor(x => x.PhoneNumber).NotEmpty().MaximumLength(20);
		RuleFor(x => x.Province).NotEmpty().MaximumLength(100);
		RuleFor(x => x.District).NotEmpty().MaximumLength(100);
		RuleFor(x => x.StreetLine).NotEmpty().MaximumLength(255);
	}
}
