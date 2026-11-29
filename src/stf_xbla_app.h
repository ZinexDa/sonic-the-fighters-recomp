#pragma once

#include <rex/app/title_app.h>

#include "generated/default/stf_xbla_init.h"
#include "input/input_mapper.h"

class StfXblaApp final : public rex::app::TitleApp {
 public:
  StfXblaApp() : TitleApp("stf_xbla", kPPCImageConfig) {}

 protected:
  [[nodiscard]] rex::Result<void> OnConfigure(rex::SettingsRegistry& settings) override {
    return stf::input::InputMapper::Configure(settings);
  }
};
