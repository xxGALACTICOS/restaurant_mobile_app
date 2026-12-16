import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void closeClinicFlutterScreen(BuildContext context) {
  final navigator = Navigator.of(context);

  if (navigator.canPop()) {
    navigator.pop();
  } else {
    SystemNavigator.pop();
  }
}
