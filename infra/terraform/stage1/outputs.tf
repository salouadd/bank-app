output "instance_id" {
  value = aws_instance.app_host.id
}

output "public_ip" {
  description = "IP publique fixe (Elastic IP) : à indiquer une fois sur duckdns.org"
  value       = aws_eip.app_host.public_ip
}

output "availability_zone" {
  value = aws_instance.app_host.availability_zone
}

output "security_group_id" {
  value = aws_security_group.app_host.id
}

output "ssm_session_command" {
  value = "aws ssm start-session --region ${var.region} --target ${aws_instance.app_host.id}"
}

output "ssh_via_ssm_command" {
  description = "SSH à travers SSM (port 22 fermé côté Internet)"
  value       = "ssh -i ~/.ssh/neobank-app-host -o ProxyCommand='aws ssm start-session --region ${var.region} --target %h --document-name AWS-StartSSHSession --parameters portNumber=%p' ubuntu@${aws_instance.app_host.id}"
}
